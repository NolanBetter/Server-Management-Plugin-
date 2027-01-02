package dev.nolanbetter.servermanagement;

import dev.nolanbetter.servermanagement.bedrock.Bedrock;
import dev.nolanbetter.servermanagement.errors.ErrorLog;
import dev.nolanbetter.servermanagement.lag.LagService;
import dev.nolanbetter.servermanagement.menu.MenuManager;
import dev.nolanbetter.servermanagement.web.WebLogin;
import dev.nolanbetter.servermanagement.world.Powers;
import dev.nolanbetter.servermanagement.world.WorldPresence;
import dev.nolanbetter.servermanagement.world.WorldService;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;

public final class ServerManagement extends JavaPlugin implements Listener {
    private static final long ALERT_COOLDOWN = 5_000;
    /** So nobody can flood the owner's chat by trying lots of different things. */
    private static final long CHAT_COOLDOWN = 1_000;
    private static final long MACHINE_ALERT_COOLDOWN = 10 * 60_000;

    private Rules rules;
    private ActivityLog activity;
    private PlayerService players;
    private OpGuard opGuard;
    private ItemGuard itemGuard;
    private Updater updater;
    private Restarter restarter;
    private MenuManager menu;
    private WorldService worlds;
    private Powers powers;
    private LagService lag;
    private WhitelistGuard whitelist;
    private ErrorLog errors;
    private int trustedTick = -1;
    private @Nullable Bedrock bedrock;
    private @Nullable WebLogin web;
    private final Map<String, Long> lastAlerts = new HashMap<>();

    @Override
    public void onLoad() {
        errors = new ErrorLog(this);
        errors.listen();
    }

    @Override
    public void onEnable() {
        rules = new Rules(this);
        rules.load();
        bedrock = Bedrock.find();
        worlds = new WorldService(this);
        activity = new ActivityLog(this);
        activity.load();
        players = new PlayerService(this);
        opGuard = new OpGuard(this);
        itemGuard = new ItemGuard(this);
        updater = new Updater(this, getFile());
        restarter = new Restarter(this);
        menu = new MenuManager(this);
        lag = new LagService(this);
        whitelist = new WhitelistGuard(this);

        var plugins = getServer().getPluginManager();
        plugins.registerEvents(this, this);
        CommandGuard commands = new CommandGuard(this);
        plugins.registerEvents(commands, this);
        powers = new Powers(this, commands.scanner());
        plugins.registerEvents(powers, this);
        WorldPresence presence = new WorldPresence(this);
        plugins.registerEvents(presence, this);
        plugins.registerEvents(new BlockGuard(this), this);
        plugins.registerEvents(itemGuard, this);
        plugins.registerEvents(menu, this);
        plugins.registerEvents(restarter, this);
        plugins.registerEvents(whitelist, this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            new ManagementCommand(this).register(event.registrar());
            new MenuCommands(this).register(event.registrar());
        });

        errors.start();
        worlds.start();
        presence.start();
        lag.start();
        opGuard.start();
        itemGuard.start();
        updater.start();
        restarter.start();

        Bukkit.getScheduler().runTask(this, this::replaceMultiverse);
        startWeb();

        if (!Bukkit.getServerConfig().isProxyOnlineMode()) {
            getLogger().warning("This server is in offline (cracked) mode, so anyone can join as \"" + rules.ownerLabel()
                + "\" and get your menu. Turn on online-mode, or use a login plugin with a password.");
        }
    }

    private void startWeb() {
        Plugin eagler = getServer().getPluginManager().getPlugin("EaglercraftXServer");
        if (eagler == null || !eagler.isEnabled()) return;
        try {
            web = new WebLogin(this, eagler);
            web.start();
            getServer().getPluginManager().registerEvents(web, this);
        } catch (ReflectiveOperationException | RuntimeException e) {
            web = null;
            getLogger().log(Level.WARNING, "Browser players can't join on this version of Paper", e);
        }
    }

    @Override
    public void onDisable() {
        if (web != null) web.stop();
        if (menu != null) menu.closeAll();
        if (worlds != null) worlds.stop();
        if (updater != null) updater.stop();
        if (restarter != null) restarter.stop();
        if (errors != null) errors.stop();
    }

    public Rules rules() {
        return rules;
    }

    public ActivityLog activity() {
        return activity;
    }

    public PlayerService players() {
        return players;
    }

    public OpGuard opGuard() {
        return opGuard;
    }

    public Updater updater() {
        return updater;
    }

    public Restarter restarter() {
        return restarter;
    }

    /** Null when Floodgate isn't installed. */
    public @Nullable Bedrock bedrock() {
        return bedrock;
    }

    public boolean isBedrock(Player player) {
        return bedrock != null && bedrock.isPlaying(player.getUniqueId());
    }

    /** Null when EaglerXServer isn't installed. */
    public @Nullable WebLogin web() {
        return web;
    }

    /** Somebody who plays Eaglercraft in the browser, without a Minecraft account. */
    public boolean isBrowser(Player player) {
        return web != null && web.isBrowserPlayer(player);
    }

    public WorldService worlds() {
        return worlds;
    }

    public LagService lag() {
        return lag;
    }

    public ErrorLog errors() {
        return errors;
    }

    public WhitelistGuard whitelist() {
        return whitelist;
    }

    public MenuManager menu() {
        return menu;
    }

    /** First, so the rules already know the owner when anything else looks at him. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (rules.linkOwner(player)) {
            getLogger().info(player.getName() + " is now linked as an owner.");
            player.updateCommands();
        }
        if (rules.isOwner(player.getUniqueId()) && updater.waitingVersion() != null) {
            player.sendMessage(Text.good("ServerManagement " + updater.waitingVersion() + " is downloaded. It switches on at the next restart."));
        }
        if (rules.isOwner(player.getUniqueId()) && Bukkit.getPluginManager().getPlugin("Multiverse-Core") != null) {
            player.sendMessage(Text.info("Multiverse isn't needed anymore, so it is turned off. Its worlds are in /worlds now. You can delete the Multiverse-Core jar."));
        }
    }

    /** Applies a change right away: tab completion, and items people are already holding. */
    public void rulesChanged() {
        for (Player player : Bukkit.getOnlinePlayers()) powers.refresh(player);
        itemGuard.checkEveryone();
    }

    public void reload() {
        rules.load();
        for (Player player : Bukkit.getOnlinePlayers()) rules.linkOwner(player);
        rulesChanged();
        lag.apply();
    }

    /** What the owner wrote for the home page, possibly on several lines. */
    public String news() {
        return getConfig().getString("news", "");
    }

    public void setNews(String news, String by) {
        getConfig().set("news", news);
        saveConfig();
        activity.add(by, news.isEmpty() ? "removed the news" : "wrote new news", false);
    }

    /** Multiverse would fight over game modes, portals and spawns, so it is switched off after its worlds were taken over. */
    private void replaceMultiverse() {
        var multiverse = Bukkit.getPluginManager().getPlugin("Multiverse-Core");
        if (multiverse == null || !multiverse.isEnabled()) return;
        getLogger().info("Turning off Multiverse-Core, because this plugin takes care of the worlds now. You can delete its jar.");
        Bukkit.getPluginManager().disablePlugin(multiverse);
    }

    /** The owner or console is running a command, so a teleport during this tick may go to another world. */
    void trustTeleports() {
        trustedTick = Bukkit.getCurrentTick();
    }

    public boolean isTrustedTeleport() {
        return trustedTick == Bukkit.getCurrentTick();
    }

    // ---- telling people about blocked things ----

    void deny(Player player, Feature feature, String what) {
        player.sendActionBar(Text.bad("Only " + rules.ownerLabel() + " can use this: " + feature.title));
        report(player.getUniqueId() + feature.id + what, ALERT_COOLDOWN, player.getName(), what);
    }

    void denyMachine(Feature feature, String key, String what) {
        report(key + feature.id, MACHINE_ALERT_COOLDOWN, "Server", what);
    }

    /** Something that would have slowed the server down. */
    public void denyLag(String key, String what) {
        report(key, MACHINE_ALERT_COOLDOWN, "Server", what);
    }

    public void denyLag(String key, String who, String what) {
        report(key, ALERT_COOLDOWN, who, what);
    }

    private void report(String key, long cooldown, String who, String what) {
        long now = System.currentTimeMillis();
        lastAlerts.values().removeIf(time -> now - time > MACHINE_ALERT_COOLDOWN);
        if (isTooSoon(key, cooldown, now)) return;
        activity.add(who, what, true);
        getLogger().info("Blocked: " + who + ": " + what);
        if (getConfig().getBoolean("alerts", true) && !isTooSoon("chat " + who, CHAT_COOLDOWN, now)) {
            tellOwners(Component.text("Blocked ", NamedTextColor.RED)
                .append(Component.text(who, NamedTextColor.WHITE))
                .append(Component.text(": " + what, NamedTextColor.GRAY)));
        }
    }

    private boolean isTooSoon(String key, long cooldown, long now) {
        Long last = lastAlerts.get(key);
        if (last != null && now - last < cooldown) return true;
        lastAlerts.put(key, now);
        return false;
    }

    void tellOwners(Component message) {
        for (UUID owner : rules.ownerIds()) {
            Player player = Bukkit.getPlayer(owner);
            if (player != null) player.sendMessage(message);
        }
    }
}
