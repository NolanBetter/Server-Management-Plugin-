package dev.nolanbetter.servermanagement;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import org.bukkit.Bukkit;

/** What was blocked and what was changed, newest first. Also kept in activity.log. */
public final class ActivityLog {
    private static final int KEEP = 200;

    public record Entry(Instant time, String who, String what, boolean blocked) {}

    private final ServerManagement plugin;
    private final Path file;
    private final Deque<Entry> entries = new ArrayDeque<>();

    ActivityLog(ServerManagement plugin) {
        this.plugin = plugin;
        this.file = plugin.getDataFolder().toPath().resolve("activity.log");
    }

    void load() {
        if (!Files.exists(file)) return;
        try {
            List<String> lines = Files.readAllLines(file);
            List<String> recent = lines.subList(Math.max(0, lines.size() - KEEP), lines.size());
            for (String line : recent) {
                String[] parts = line.split("\t", 4);
                if (parts.length < 4) continue;
                entries.addFirst(new Entry(Instant.parse(parts[0]), parts[2], parts[3], parts[1].equals("BLOCKED")));
            }
            if (lines.size() > 5000) Files.write(file, recent);
        } catch (IOException | DateTimeParseException e) {
            plugin.getLogger().warning("Could not read activity.log: " + e.getMessage());
        }
    }

    public void add(String who, String what, boolean blocked) {
        String text = what.replaceAll("[\\t\\r\\n]+", " ");
        if (text.length() > 300) text = text.substring(0, 300) + "...";
        Entry entry = new Entry(Instant.now(), who, text, blocked);
        entries.addFirst(entry);
        while (entries.size() > KEEP) entries.removeLast();
        String line = entry.time() + "\t" + (blocked ? "BLOCKED" : "CHANGED") + "\t" + who + "\t" + text + "\n";
        if (plugin.isEnabled()) Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> write(line));
    }

    private synchronized void write(String line) {
        try {
            Files.writeString(file, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not write activity.log: " + e.getMessage());
        }
    }

    public List<Entry> entries() {
        return List.copyOf(entries);
    }
}
