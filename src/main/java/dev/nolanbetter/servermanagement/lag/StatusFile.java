package dev.nolanbetter.servermanagement.lag;

import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.menu.ClientView;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** How the server is doing, in a small file that is written again every minute. For looking at it from outside the game. */
final class StatusFile {
    private static final double GIGABYTE = 1 << 30;
    private static final int PLACES = 8;

    private final ServerManagement plugin;
    private final LagService lag;
    private final Path file;

    StatusFile(ServerManagement plugin, LagService lag) {
        this.plugin = plugin;
        this.lag = lag;
        file = plugin.getDataFolder().toPath().resolve("status.txt");
    }

    void save() {
        String text = text();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Files.writeString(file, text);
            } catch (IOException e) {
                plugin.getLogger().warning("Could not write status.txt: " + e.getMessage());
            }
        });
    }

    private String text() {
        StringBuilder text = new StringBuilder("Written every minute while the server is on.\n\nTime: " + Instant.now().truncatedTo(ChronoUnit.SECONDS) + " (UTC)\n");
        text.append(String.format(Locale.ROOT, "Tick: %.1f ms, over 50 is lag%s%n", lag.tickMilliseconds(), lag.isDistanceLowered() ? ", so everybody sees less far now" : ""));
        List<Player> players = Bukkit.getOnlinePlayers().stream().<Player>map(player -> player).filter(ClientView::isRealPlayer).toList();
        text.append("Players: ").append(players.size()).append('\n');
        for (Player player : players) text.append("  ").append(player.getName()).append(" in ").append(lag.title(player.getWorld())).append('\n');
        text.append("Fight Bots: ").append(lag.bots()).append('\n');
        Runtime java = Runtime.getRuntime();
        text.append(String.format(Locale.ROOT, "Memory of Java: %.1f of %.1f GB%n", (java.totalMemory() - java.freeMemory()) / GIGABYTE, java.maxMemory() / GIGABYTE));
        text.append("Whitelist: ").append(Bukkit.hasWhitelist() ? "on" : "off").append('\n');
        text.append("Errors: ").append(plugin.errors().total()).append('\n');
        for (Map.Entry<Crowd, Integer> total : lag.totals().entrySet()) {
            if (total.getValue() > 0) text.append("All ").append(total.getKey().title).append(": ").append(total.getValue()).append('\n');
        }
        for (String place : lag.fullest(PLACES)) text.append("Full place: ").append(place).append('\n');
        return text.toString();
    }
}
