package dev.nolanbetter.servermanagement;

import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.jspecify.annotations.Nullable;

/**
 * Restarts the server to finish an update once no real player is online.
 *
 * <p>A plugin can only stop the server. With a restart script Spigot starts it again, and on a hosting
 * panel the host does. Since not every host does that, it has to be tried once with the owner around.
 */
public final class Restarter implements Listener {
    /** A host starts the server right away. Anything slower was a person pressing the button. */
    private static final Duration BY_ITSELF = Duration.ofSeconds(75);
    /** Hosts may see two stops shortly after each other as a crash loop and give up. */
    private static final Duration MIN_UPTIME = Duration.ofMinutes(5);
    private static final int EMPTY_SECONDS = 60;

    private final ServerManagement plugin;
    private final File file;
    private final YamlConfiguration data;
    private boolean stopping;
    private int emptyFor;
    private @Nullable String news;
    private boolean goodNews;

    Restarter(ServerManagement plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "restart.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    void start() {
        long stoppedAt = data.getLong("stopped-at");
        if (stoppedAt > 0) checkLastRestart(Duration.ofMillis(ManagementFactory.getRuntimeMXBean().getStartTime() - stoppedAt));
        Bukkit.getScheduler().runTaskTimer(plugin, this::restartIfEmpty, 20, 20);
    }

    private void checkLastRestart(Duration off) {
        boolean works = off.compareTo(BY_ITSELF) <= 0;
        boolean test = data.getBoolean("test");
        data.set("stopped-at", null);
        data.set("test", null);
        data.set("works", works);
        save();
        if (test || !works) {
            plugin.getConfig().set("updates.restart-when-empty", works);
            plugin.saveConfig();
        }
        goodNews = works;
        if (works && test) news = "The restart test worked, so Restart When Empty is on.";
        if (!works) news = "Your host didn't start the server again by itself (it was off for " + Durations.format(off)
            + "), so Restart When Empty is off. Look for auto restart or crash detection in your host's panel.";
        if (news != null) plugin.getLogger().info(news);
    }

    /** True once a restart has been seen to work, or when Spigot has a script for it. */
    public boolean works() {
        return data.getBoolean("works") || hasScript();
    }

    private static boolean hasScript() {
        String script = YamlConfiguration.loadConfiguration(new File("spigot.yml")).getString("settings.restart-script", "");
        return !script.isBlank() && new File(script.split(" ")[0]).isFile();
    }

    /** Restarts now, whoever is online, to see if the server comes back. */
    public void test(String by) {
        plugin.activity().add(by, "restarted the server to test Restart When Empty", false);
        data.set("test", true);
        restart();
    }

    private void restart() {
        stopping = true;
        if (hasScript()) Bukkit.restart();
        else Bukkit.shutdown();
    }

    /** Called when the plugin switches off, which is as close to the real stop as it gets. */
    void stop() {
        if (!stopping) return;
        data.set("stopped-at", System.currentTimeMillis());
        save();
    }

    private void restartIfEmpty() {
        String version = plugin.updater().waitingVersion();
        boolean ready = version != null && !stopping
            && plugin.getConfig().getBoolean("updates.restart-when-empty")
            && plugin.players().online().isEmpty()
            && ManagementFactory.getRuntimeMXBean().getUptime() > MIN_UPTIME.toMillis();
        emptyFor = ready ? emptyFor + 1 : 0;
        if (emptyFor < EMPTY_SECONDS) return;
        plugin.getLogger().info("Nobody is online, restarting to finish the update to " + version + ".");
        restart();
    }

    @EventHandler(priority = EventPriority.HIGH)
    void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (news == null || !plugin.rules().isOwner(player.getUniqueId())) return;
        player.sendMessage(goodNews ? Text.good(news) : Text.bad(news));
        news = null;
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save restart.yml: " + e.getMessage());
        }
    }
}
