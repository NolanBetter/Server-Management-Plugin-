package dev.nolanbetter.servermanagement.web;

import dev.nolanbetter.servermanagement.ServerManagement;
import io.netty.channel.Channel;
import io.netty.util.AttributeKey;
import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.event.connection.configuration.AsyncPlayerConnectionConfigureEvent;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/**
 * Asks browser players for a password before they get in. Whoever uses a name first picks its password. Old versions of
 * Eaglercraft have a password screen of their own, new ones get a pop-up window from us while they connect.
 * EaglerXServer's classes are only looked up here, so the plugin also works without it.
 */
final class WebPasswords implements Listener {
    private static final String API = "net.lax1dude.eaglercraft.backend.server.api.";
    private static final String SWITCH = "enable_authentication_events: ";
    /** Minecraft 1.21.6, the first version with pop-up windows. */
    private static final int FIRST_WITH_WINDOWS = 771;
    private static final int SHORTEST = 4, LONGEST = PasswordWindow.LONGEST, MOST_TRIES = 10, WINDOWS_IN_A_ROW = 5;
    private static final long TRIES_MEMORY = Duration.ofMinutes(10).toMillis();
    /** Sits on the connection itself, so somebody else who uses the same name at the same moment can't profit from it. */
    private static final AttributeKey<Pass> PASS = AttributeKey.valueOf("servermanagement_pass");

    private record Tries(int wrong, long since) {}

    /** Without "proven" they still have to give the password. The token is for the browser to keep, if it is a new one. */
    private record Pass(boolean proven, byte @Nullable [] token) {}

    private interface Handler {
        void handle(EaglerEvent event, String name) throws IOException, ReflectiveOperationException;
    }

    private final ServerManagement plugin;
    private final Plugin eagler;
    private final WebLogin login;
    private final WebAccounts accounts;
    private final Map<String, Tries> tries = new ConcurrentHashMap<>();
    private final PasswordWindow window = new PasswordWindow();

    WebPasswords(ServerManagement plugin, Plugin eagler, WebLogin login, WebAccounts accounts) {
        this.plugin = plugin;
        this.eagler = eagler;
        this.login = login;
        this.accounts = accounts;
    }

    void start() throws ReflectiveOperationException {
        on("EaglercraftAuthCheckRequiredEvent", this::onHello);
        on("EaglercraftAuthCookieEvent", this::onBrowser);
        on("EaglercraftAuthPasswordEvent", this::onPassword);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(window, plugin);
        if (!(boolean) eaglerApi().getMethod("isAuthenticationEventsEnabled").invoke(eaglerInstance())) turnOn();
    }

    /** If this connection went through our checks, or still has to go through the window. */
    boolean mayLogIn(Channel channel) {
        return channel.attr(PASS).get() != null;
    }

    /** Lets the browser remember who this is, so they don't have to type the password every time. */
    void joined(Player player) {
        try {
            Pass pass = Wire.of(player).attr(PASS).getAndSet(null);
            if (pass == null || pass.token == null) return;
            Object browser = eaglerApi().getMethod("getEaglerPlayer", Object.class).invoke(eaglerInstance(), player);
            if (browser == null) return;
            Class<?> type = eaglerClass(API + "IEaglerPlayer");
            type.getMethod("setCookieData", byte[].class, long.class, TimeUnit.class)
                .invoke(browser, pass.token, WebAccounts.REMEMBERED.toDays(), TimeUnit.DAYS);
        } catch (ReflectiveOperationException | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "The browser of " + player.getName() + " can't remember the password", e);
        }
    }

    // ---- the three steps ----

    private void onHello(EaglerEvent event, String name) throws ReflectiveOperationException {
        event.set("setNicknameSelectionEnabled", boolean.class, false);
        event.set("setEnableCookieAuth", boolean.class, true);
        event.answer("setUseAuthType", "PLAINTEXT");
        event.answer("setAuthRequired", hasWindows(event) ? "SKIP" : "REQUIRE");
        event.set("setAuthMessage", String.class, accounts.exists(name) ? "This name has a password. Is it you?" : "New name! Make up a password for it.");
    }

    /** Happens first, unless they typed a password already. Eaglercraft sends what we told it to remember last time, if anything. */
    private void onBrowser(EaglerEvent event, String name) throws ReflectiveOperationException {
        boolean known = accounts.remembers(name, (byte[]) event.get("getCookieData"));
        if (!known && !hasWindows(event)) {
            event.call("setLoginPasswordRequired");
            return;
        }
        if (hasWindows(event)) useOldMessages(channel(event));
        channel(event).attr(PASS).set(new Pass(known, null));
        event.call("setLoginAllowed");
    }

    /** The new versions can only read the old kind of message, so without this a banned player sees an empty reason. */
    private static void useOldMessages(Channel channel) {
        try {
            Object handshake = channel.pipeline().get(WebLogin.BROWSER);
            handshake.getClass().getField("canSendV3Kick").setBoolean(handshake, false);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Then they just don't get to see the reason.
        }
    }

    /** From the password screen of old versions. */
    private void onPassword(EaglerEvent event, String name) throws IOException, ReflectiveOperationException {
        byte[] password = (byte[]) event.get("getAuthPasswordDataResponse");
        String problem = accounts.exists(name) ? checkPassword(name, password) : newAccount(name, password);
        if (problem != null) {
            event.refuse(problem);
            return;
        }
        channel(event).attr(PASS).set(new Pass(true, (boolean) event.get("getCookiesEnabled") ? accounts.remember(name) : null));
        event.call("setLoginAllowed");
    }

    /** New versions get here while they are still connecting. They only get into a world once this is done. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onConfigure(AsyncPlayerConnectionConfigureEvent event) {
        PlayerConfigurationConnection connection = event.getConnection();
        String name = connection.getProfile().getName();
        if (name == null || !WebNames.id(name).equals(connection.getProfile().getId())) return;
        try {
            Channel channel = Wire.of(connection);
            Pass pass = channel.attr(PASS).get();
            if (pass != null && pass.proven) return;
            String problem = pass == null ? "You didn't come in through the front door." : askForPassword(connection, name);
            if (problem == null) channel.attr(PASS).set(new Pass(true, null)); // these versions can't remember anything
            else connection.disconnect(Component.text(problem));
        } catch (IOException | ReflectiveOperationException | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Could not check the password of " + name, e);
            connection.disconnect(Component.text("Something went wrong while checking your password. Try again."));
        }
    }

    /** Null if they got it right, otherwise why they can't join. */
    private @Nullable String askForPassword(PlayerConfigurationConnection connection, String name) throws IOException {
        String problem = null;
        for (int i = 0; i < WINDOWS_IN_A_ROW; i++) {
            boolean isNew = !accounts.exists(name);
            PasswordWindow.Answer answer = window.ask(connection, name, isNew, problem);
            if (answer == null) return "You didn't give a password.";
            byte[] password = answer.password().getBytes(StandardCharsets.UTF_8);
            if (isNew && !answer.password().equals(answer.again())) problem = "Those two weren't the same. Try again.";
            else problem = isNew ? newAccount(name, password) : checkPassword(name, password);
            if (problem == null) return null;
        }
        return problem;
    }

    private boolean hasWindows(EaglerEvent event) throws ReflectiveOperationException {
        return (int) eaglerClass(API + "IBasePendingConnection").getMethod("getMinecraftProtocol").invoke(event.connection()) >= FIRST_WITH_WINDOWS;
    }

    private Channel channel(EaglerEvent event) throws ReflectiveOperationException {
        Object netty = eaglerClass(API + "INettyChannel").getMethod("netty").invoke(event.connection());
        return (Channel) eaglerClass(API + "INettyChannel$NettyUnsafe").getMethod("getChannel").invoke(netty);
    }

    private @Nullable String newAccount(String name, byte[] password) throws IOException {
        if (password.length < SHORTEST) return "That password is too short. Use at least " + SHORTEST + " letters or numbers.";
        if (password.length > LONGEST) return "That password is too long.";
        if (!accounts.create(name, password)) return "Somebody else just took that name. Pick another one.";
        Bukkit.getScheduler().runTask(plugin, () -> plugin.activity().add(name, "joined from the browser for the first time", false));
        return null;
    }

    private @Nullable String checkPassword(String name, byte[] password) {
        long now = System.currentTimeMillis();
        tries.values().removeIf(entry -> now - entry.since > TRIES_MEMORY);
        Tries before = tries.get(key(name));
        if (before != null && before.wrong >= MOST_TRIES) return "Too many wrong passwords. Try again in 10 minutes.";
        if (password.length <= LONGEST && accounts.check(name, password)) {
            tries.remove(key(name));
            return null;
        }
        tries.merge(key(name), new Tries(1, now), (old, one) -> new Tries(old.wrong + 1, old.since));
        return "That is not the password of " + name + ". If you forgot it, ask the owner of this server.";
    }

    private static String key(String name) {
        return WebNames.id(name).toString();
    }

    // ---- EaglerXServer ----

    private void on(String event, Handler handler) throws ReflectiveOperationException {
        Class<?> type = eaglerClass(API + "bukkit.event." + event);
        Bukkit.getPluginManager().registerEvent(type.asSubclass(Event.class), this, EventPriority.NORMAL, (listener, fired) -> {
            if (!type.isInstance(fired)) return;
            EaglerEvent wrapped = new EaglerEvent(type, fired);
            try {
                String typed = new String((byte[]) wrapped.get("getAuthUsername"), StandardCharsets.US_ASCII);
                String problem = login.whyNot(typed);
                if (problem != null) wrapped.refuse(problem);
                else handler.handle(wrapped, login.nameFor(typed));
            } catch (IOException | ReflectiveOperationException | RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Could not check the password of a browser player", e);
                wrapped.refuse("Something went wrong while checking your password. Try again.");
            }
        }, plugin);
    }

    /** One of EaglerXServer's events. */
    private record EaglerEvent(Class<?> type, Event event) {
        Object get(String method) throws ReflectiveOperationException {
            return type.getMethod(method).invoke(event);
        }

        Object connection() throws ReflectiveOperationException {
            return get(isFirst() ? "getPendingConnection" : "getLoginConnection");
        }

        private boolean isFirst() {
            return type.getSimpleName().contains("CheckRequired");
        }

        void call(String method) throws ReflectiveOperationException {
            type.getMethod(method).invoke(event);
        }

        void set(String method, Class<?> kind, Object value) throws ReflectiveOperationException {
            type.getMethod(method, kind).invoke(event, value);
        }

        /** Sets one of the options of an enum. */
        void answer(String setter, String option) throws ReflectiveOperationException {
            for (Method method : type.getMethods()) {
                if (!method.getName().equals(setter) || !method.getParameterTypes()[0].isEnum()) continue;
                for (Object constant : method.getParameterTypes()[0].getEnumConstants()) {
                    if (((Enum<?>) constant).name().equals(option)) {
                        method.invoke(event, constant);
                        return;
                    }
                }
            }
            throw new NoSuchMethodException(setter + " " + option);
        }

        void refuse(String message) {
            try {
                set(isFirst() ? "kickUser" : "setLoginDenied", String.class, message);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("EaglerXServer works differently now", e); // it also keeps them out then
            }
        }
    }

    private Class<?> eaglerClass(String name) throws ClassNotFoundException {
        return Class.forName(name, true, eagler.getClass().getClassLoader());
    }

    private Class<?> eaglerApi() throws ClassNotFoundException {
        return eaglerClass(API + "IEaglerXServerAPI");
    }

    private Object eaglerInstance() throws ReflectiveOperationException {
        return eaglerClass(API + "bukkit.EaglerXServerAPI").getMethod("instance").invoke(null);
    }

    /** EaglerXServer only asks for passwords if its own settings say so, and reads those once. */
    private void turnOn() {
        Path settings = eagler.getDataFolder().toPath().resolve("settings.yml");
        try {
            String text = Files.readString(settings);
            if (!text.contains(SWITCH + "false") && !text.contains(SWITCH + "true")) throw new IOException("There is no " + SWITCH.strip() + " in it");
            Files.writeString(settings, text.replace(SWITCH + "false", SWITCH + "true"));
            plugin.getLogger().warning("Turned on passwords in EaglerXServer. Restart the server once more, until then browser players can't join.");
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Browser players can't join until you set " + SWITCH + "true in " + settings, e);
        }
    }
}
