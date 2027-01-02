package dev.nolanbetter.servermanagement.lag;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.menu.ClientView;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/** Everything that keeps the server running smoothly, and the settings for it. */
public final class LagService implements Listener {
    private static final int SECOND = 20, COUNT_EVERY = 2 * SECOND, CHECK_EVERY = 5 * SECOND;
    /** Nobody sees less than this, however busy it is. */
    public static final int NEAREST = 6, FARTHEST = 32;
    public static final int MOST_BOTS = 1000;
    private static final int LEAST_SIMULATION = 4;

    private final ServerManagement plugin;
    private final CrowdControl crowds;
    private final MachineBrake machines;
    private final Pace pace = new Pace();
    private final StatusFile status;
    private @Nullable Boolean botsComeBack;

    public LagService(ServerManagement plugin) {
        this.plugin = plugin;
        crowds = new CrowdControl(plugin, this);
        machines = new MachineBrake(plugin, this);
        status = new StatusFile(plugin, this);
    }

    public void start() {
        for (Listener listener : List.of(this, crowds, machines)) Bukkit.getPluginManager().registerEvents(listener, plugin);
        var scheduler = Bukkit.getScheduler();
        scheduler.runTaskTimer(plugin, crowds::countEverything, COUNT_EVERY, COUNT_EVERY);
        scheduler.runTaskTimer(plugin, machines::everySecond, SECOND, SECOND);
        scheduler.runTaskTimer(plugin, this::checkPace, CHECK_EVERY, CHECK_EVERY);
        scheduler.runTask(plugin, this::apply); // once Fight Bot is there too
        scheduler.runTaskTimer(plugin, this::keepBotLimit, 60 * SECOND, 60 * SECOND);
        scheduler.runTaskTimer(plugin, status::save, 30 * SECOND, 60 * SECOND);
    }

    /** Puts the settings that belong to the worlds and to Fight Bot in place. */
    public void apply() {
        Bukkit.getWorlds().forEach(this::applyDistance);
        limitBots();
        botsComeBack = readComeBack();
    }

    // ---- how it is going ----

    /** How long a tick took on average during the last 5 seconds. Over 50 the whole game slows down. */
    public double tickMilliseconds() {
        return Arrays.stream(Bukkit.getServer().getTickTimes()).average().orElse(0) / 1_000_000;
    }

    boolean isStruggling() {
        return tickMilliseconds() > Pace.BUSY;
    }

    public long bots() {
        return Bukkit.getOnlinePlayers().stream().filter(player -> !ClientView.isRealPlayer(player)).count();
    }

    public boolean hasFightBot() {
        return FightBots.plugin() != null;
    }

    public Map<Crowd, Integer> totals() {
        return crowds.totals();
    }

    /** The fullest chunks, such as "24 minecarts: Overworld 104 -56". */
    public List<String> fullest(int most) {
        return crowds.piles(most).stream().map(pile -> pile.count() + " " + pile.kind().title + ": " + title(pile.world())
            + " " + ((pile.chunkX() << 4) + 8) + " " + ((pile.chunkZ() << 4) + 8)).toList();
    }

    public String title(World world) {
        return plugin.worlds().of(world).title;
    }

    String where(Location at) {
        return title(at.getWorld()) + " " + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ();
    }

    // ---- cleaning up ----

    /** Pets, villagers and mobs with a name stay. */
    public Outcome clear(Collection<Crowd> kinds, String by) {
        int removed = crowds.clear(kinds);
        String what = String.join(", ", kinds.stream().map(kind -> kind.title).toList());
        plugin.activity().add(by, "removed " + removed + " " + what, false);
        return new Outcome(true, "Removed " + removed + " " + what + ".");
    }

    public Outcome clearBots(String by) {
        if (!hasFightBot()) return new Outcome(false, "Fight Bot isn't on this server.");
        long bots = bots();
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "fightbot remove --all");
        plugin.activity().add(by, "removed all Fight Bots", false);
        return new Outcome(true, "Removed " + bots + " Fight Bots.");
    }

    // ---- settings ----

    private void set(String key, Object value, String by, String what) {
        plugin.getConfig().set(key, value);
        plugin.saveConfig();
        plugin.activity().add(by, what, false);
    }

    public Limits limits() {
        return Limits.byName(plugin.getConfig().getString("lag.limits", "normal"));
    }

    public void setLimits(Limits limits, String by) {
        set("lag.limits", limits.name().toLowerCase(Locale.ROOT), by, "set the lag limits to " + limits.title().toLowerCase(Locale.ROOT));
    }

    public boolean stopsMachines() {
        return plugin.getConfig().getBoolean("lag.stop-machines", true);
    }

    public void setStopsMachines(boolean on, String by) {
        set("lag.stop-machines", on, by, "turned stopping lag machines " + (on ? "on" : "off"));
        machines.forget();
    }

    public int mostBots() {
        return Math.clamp(plugin.getConfig().getInt("lag.fight-bots", 100), 0, MOST_BOTS);
    }

    /** 0 means as many as they want. */
    public Outcome setMostBots(int most, String by) {
        if (!hasFightBot()) return new Outcome(false, "Fight Bot isn't on this server.");
        set("lag.fight-bots", most, by, "set the most Fight Bots to " + (most == 0 ? "no limit" : most));
        return limitBots() != null ? new Outcome(true, most == 0 ? "There is no limit on Fight Bots now." : "There can be " + most + " Fight Bots now.")
            : new Outcome(false, "This version of Fight Bot has no limit to change.");
    }

    /** Returns the limit from before, or null if there is none to change. */
    private @Nullable String limitBots() {
        Plugin bots = FightBots.plugin();
        if (bots == null) return null;
        try {
            return FightBots.set(bots, FightBots.Setting.MOST, String.valueOf(mostBots()));
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Could not change the limit of Fight Bot", e);
            return null;
        }
    }

    /** Whether the bots come back after a restart. Null if Fight Bot isn't here or can't do that. */
    public @Nullable Boolean botsComeBack() {
        return botsComeBack;
    }

    public Outcome setBotsComeBack(boolean on, String by) {
        Plugin bots = FightBots.plugin();
        if (bots == null) return new Outcome(false, "Fight Bot isn't on this server.");
        try {
            if (FightBots.set(bots, FightBots.Setting.COME_BACK, String.valueOf(on)) == null) return new Outcome(false, "This version of Fight Bot can't change that.");
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Could not change the settings of Fight Bot", e);
            return new Outcome(false, "Could not change the settings of Fight Bot.");
        }
        botsComeBack = on;
        plugin.activity().add(by, "made Fight Bots " + (on ? "come back" : "stay away") + " after a restart", false);
        return new Outcome(true, on ? "Fight Bots come back after a restart." : "Fight Bots don't come back after a restart.");
    }

    private @Nullable Boolean readComeBack() {
        Plugin bots = FightBots.plugin();
        if (bots == null) return null;
        try {
            String value = FightBots.get(bots, FightBots.Setting.COME_BACK);
            return value == null ? null : Boolean.valueOf(value);
        } catch (IOException e) {
            return null;
        }
    }

    /** Everybody who may use Fight Bot can also change its settings. */
    private void keepBotLimit() {
        botsComeBack = readComeBack();
        String before = limitBots();
        if (before != null && !before.equals(String.valueOf(mostBots()))) plugin.denyLag("bot limit", "Somebody changed the most Fight Bots to " + before
            + ". It is " + mostBots() + " again. You can change it on the Lag page or with /sm lag bots");
    }

    // ---- how far everybody sees ----

    public boolean isSmart() {
        return plugin.getConfig().getBoolean("lag.smart-distance", true);
    }

    public void setSmart(boolean on, String by) {
        set("lag.smart-distance", on, by, "turned the smart view distance " + (on ? "on" : "off"));
        pace.reset();
        Bukkit.getWorlds().forEach(this::applyDistance);
    }

    public int friendWorldDistance() {
        return Math.clamp(plugin.getConfig().getInt("worlds.view-distance", 12), NEAREST, FARTHEST);
    }

    public void setFriendWorldDistance(int chunks, String by) {
        set("worlds.view-distance", chunks, by, "set how far friends' worlds can be seen to " + chunks + " chunks");
        Bukkit.getWorlds().forEach(this::applyDistance);
    }

    public boolean isDistanceLowered() {
        return pace.isLowered();
    }

    private void checkPace() {
        if (isSmart() && pace.check(tickMilliseconds())) Bukkit.getWorlds().forEach(this::applyDistance);
    }

    @EventHandler
    void onWorldLoad(WorldLoadEvent event) {
        applyDistance(event.getWorld());
    }

    private void applyDistance(World world) {
        WorldInfo info = plugin.worlds().of(world);
        int normal = info.isFriendWorld() ? Math.min(Bukkit.getViewDistance(), friendWorldDistance()) : Bukkit.getViewDistance();
        int view = pace.distance(normal, NEAREST), simulation = Math.min(view, pace.distance(Bukkit.getSimulationDistance(), LEAST_SIMULATION));
        if (world.getSimulationDistance() != simulation) world.setSimulationDistance(simulation);
        if (world.getViewDistance() != view) world.setViewDistance(view);
    }
}
