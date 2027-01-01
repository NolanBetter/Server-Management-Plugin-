package dev.nolanbetter.servermanagement.web;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.PlayerService.Person;
import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.WhitelistGuard;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/**
 * Lets people who play in their browser (Eaglercraft, through the EaglerXServer plugin) join while the server stays in
 * online mode. They have no Minecraft account to check, so they always get a name and id that no account can have.
 * Every other connection still has to log in to Minecraft: this never touches it.
 */
public final class WebLogin implements Listener {
    /** EaglerXServer puts this in a connection only after it turned out to be a browser. */
    static final String BROWSER = "eagler-handshake";
    /** Floodgate looks for Bedrock players here, and fails on a browser connection. */
    private static final String BEDROCK = "floodgate_data_handler";
    private static final String OURS = "servermanagement_web";
    private static final String HELLO = "ServerboundHelloPacket";
    private static final String OFF = "Playing from the browser is turned off on this server.";
    private static final Key KEY = Key.key("servermanagement", "web");

    private final ServerManagement plugin;
    private final WebAccounts accounts;
    private final WebPasswords passwords;

    public WebLogin(ServerManagement plugin, Plugin eagler) {
        this.plugin = plugin;
        accounts = new WebAccounts(new File(plugin.getDataFolder(), "browser-players.yml"));
        passwords = new WebPasswords(plugin, eagler, this, accounts);
    }

    public WebAccounts accounts() {
        return accounts;
    }

    public boolean isOn() {
        return plugin.getConfig().getBoolean("web.enabled");
    }

    public void setOn(boolean on, String by) {
        plugin.getConfig().set("web.enabled", on);
        plugin.saveConfig();
        plugin.activity().add(by, "turned playing from the browser " + (on ? "on" : "off"), false);
        if (on) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (isBrowserPlayer(player)) player.kick(Component.text(OFF));
        }
    }

    public boolean mayMakeWorlds() {
        return plugin.getConfig().getBoolean("web.make-worlds");
    }

    public void setMayMakeWorlds(boolean on, String by) {
        plugin.getConfig().set("web.make-worlds", on);
        plugin.saveConfig();
        plugin.activity().add(by, (on ? "let" : "stopped") + " browser players " + (on ? "make" : "making") + " worlds", false);
    }

    /** For somebody who forgot theirs. The old one stops working. */
    public Outcome newPassword(String fullName, String by) {
        String name = accounts.find(fullName);
        if (name == null) return new Outcome(false, "There is no browser player called " + fullName + ".");
        try {
            String password = accounts.newPassword(name);
            plugin.activity().add(by, "gave " + name + " a new password", false);
            return new Outcome(true, "The new password of " + name + " is " + password);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Could not save the new password of " + name, e);
            return new Outcome(false, "The new password couldn't be saved. The console says why.");
        }
    }

    public String prefix() {
        return plugin.getConfig().getString("web.prefix", "Web-");
    }

    /** Why somebody with this name can't join, or null if they can. */
    @Nullable String whyNot(String name) {
        if (!isOn()) return OFF;
        if (plugin.whitelist().isClosed() && !plugin.rules().isOwner(WebNames.id(nameFor(name)))) return WhitelistGuard.JAVA_ONLY;
        return WebNames.isFine(name) ? null : "Pick a name of 3 to 16 letters, numbers or _ first.";
    }

    String nameFor(String name) {
        return WebNames.full(prefix(), name);
    }

    /** A browser player who has been here before, or null. */
    public @Nullable Person find(String fullName) {
        String name = accounts.find(fullName);
        return name == null ? null : new Person(WebNames.id(name), name);
    }

    public void start() throws ReflectiveOperationException {
        Class<?> type = Class.forName("io.papermc.paper.network.ChannelInitializeListener");
        InvocationHandler watch = (proxy, method, args) -> switch (method.getName()) {
            case "afterInitChannel" -> {
                watch((Channel) args[0]);
                yield null;
            }
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            default -> "ServerManagement web players";
        };
        passwords.start();
        holder("addListener", Key.class, type).invoke(null, KEY, Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, watch));
    }

    public void stop() {
        try {
            holder("removeListener", Key.class).invoke(null, KEY);
        } catch (ReflectiveOperationException e) {
            plugin.getLogger().log(Level.WARNING, "Could not stop listening for browser players", e);
        }
    }

    private static Method holder(String name, Class<?>... types) throws ReflectiveOperationException {
        return Class.forName("io.papermc.paper.network.ChannelInitializeListenerHolder").getMethod(name, types);
    }

    private void watch(Channel channel) {
        if (channel.pipeline().get("packet_handler") == null) return;
        String next = channel.pipeline().get(BEDROCK) != null ? BEDROCK : "packet_handler";
        channel.pipeline().addBefore(next, OURS, new ChannelInboundHandlerAdapter() {
            @Override
            public void channelRead(ChannelHandlerContext context, Object packet) throws Exception {
                boolean browser = context.pipeline().get(BROWSER) != null;
                if (browser && context.pipeline().get(BEDROCK) != null) context.pipeline().remove(BEDROCK);
                if (!packet.getClass().getSimpleName().equals(HELLO)) {
                    super.channelRead(context, packet);
                    return;
                }
                context.pipeline().remove(this); // a connection says hello once
                if (!browser) context.fireChannelRead(packet);
                else logIn(context.pipeline().get("packet_handler"), packet);
            }
        });
    }

    /** What the server itself does for a player in offline mode. */
    private void logIn(Object connection, Object hello) throws ReflectiveOperationException {
        Object login = connection.getClass().getMethod("getPacketListener").invoke(connection);
        String name = (String) hello.getClass().getMethod("name").invoke(hello);
        String fullName = nameFor(name);
        String problem = whyNot(name);
        if (problem == null && !passwords.mayLogIn(Wire.of(connection))) problem = "This server isn't ready for browser players yet. Try again later.";
        if (problem != null) {
            disconnect(login, problem);
            return;
        }
        UUID id = WebNames.id(fullName);
        login.getClass().getField("requestedUsername").set(login, fullName);
        login.getClass().getField("requestedUuid").set(login, id);
        Class<?> profileType = Class.forName("com.mojang.authlib.GameProfile");
        Object profile = profileType.getConstructor(UUID.class, String.class).newInstance(id, fullName);
        // Other plugins may take their time in the login event, which must not hold up the network.
        Thread.startVirtualThread(() -> {
            try {
                Object checked = method(login, "callPlayerPreLoginEvents", profileType).invoke(login, profile);
                method(login, "startOfflineClientVerification", profileType).invoke(login, checked);
            } catch (ReflectiveOperationException | RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Could not log in browser player " + fullName, e);
                try {
                    disconnect(login, "Something went wrong while joining. Try again.");
                } catch (ReflectiveOperationException ignored) {
                    // The connection is gone already.
                }
            }
        });
    }

    @EventHandler
    void onJoined(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!isBrowserPlayer(player)) return;
        passwords.joined(player);
        // A browser can't handle as much as the real game.
        int farthest = Math.clamp(plugin.getConfig().getInt("web.view-distance", 8), 2, 32);
        if (player.getViewDistance() > farthest) player.setViewDistance(farthest);
        if (player.getSendViewDistance() > farthest) player.setSendViewDistance(farthest);
    }

    /** Messages are signed with a Minecraft account, and the server refuses unsigned ones unless told otherwise. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!isBrowserPlayer(player)) return;
        try {
            Object handle = player.getClass().getMethod("getHandle").invoke(player);
            Object connection = handle.getClass().getField("connection").get(handle);
            Field decoder = connection.getClass().getDeclaredField("signedMessageDecoder");
            decoder.setAccessible(true);
            BooleanSupplier signingRequired = () -> false;
            decoder.set(connection, decoder.getType().getMethod("unsigned", UUID.class, BooleanSupplier.class)
                .invoke(null, player.getUniqueId(), signingRequired));
        } catch (ReflectiveOperationException | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, player.getName() + " can't chat", e);
        }
    }

    public boolean isBrowserPlayer(Player player) {
        return player.getUniqueId().equals(WebNames.id(player.getName()));
    }

    private static void disconnect(Object login, String reason) throws ReflectiveOperationException {
        login.getClass().getMethod("disconnect", String.class).invoke(login, reason);
    }

    private static Method method(Object login, String name, Class<?> type) throws ReflectiveOperationException {
        Method method = login.getClass().getDeclaredMethod(name, type);
        method.setAccessible(true);
        return method;
    }
}
