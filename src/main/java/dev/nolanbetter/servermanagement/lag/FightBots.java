package dev.nolanbetter.servermanagement.lag;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.jspecify.annotations.Nullable;

/** The limit on how many Fight Bots there can be. Fight Bot keeps to it by itself, but it has to be in its own settings. */
final class FightBots {
    /** The same word is used in several parts of that file, and this is the part that counts for every bot. */
    private static final String PART = "performance:";
    private static final Pattern LIMIT = Pattern.compile("(  max-bots:\\s*)(\\d{1,9})(.*)");

    private FightBots() {}

    static @Nullable Plugin plugin() {
        Plugin bots = Bukkit.getPluginManager().getPlugin("FightBot");
        return bots != null && bots.isEnabled() ? bots : null;
    }

    /** Sets the limit and returns what it was before, or null if this version of Fight Bot doesn't have one. */
    static @Nullable Integer limit(Plugin bots, int most) throws IOException {
        Path file = bots.getDataFolder().toPath().resolve("config.yml");
        List<String> lines = new ArrayList<>(Files.readAllLines(file));
        int at = find(lines);
        if (at < 0) return null;
        Matcher limit = LIMIT.matcher(lines.get(at));
        if (!limit.matches()) return null;
        int before = Integer.parseInt(limit.group(2));
        if (before != most) {
            lines.set(at, limit.group(1) + most + limit.group(3));
            Files.write(file, lines);
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "fightbot reload");
        }
        return before;
    }

    /** The line with the limit, or -1. */
    static int find(List<String> lines) {
        boolean inside = false;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (!line.isBlank() && !line.startsWith(" ") && !line.startsWith("#")) inside = line.startsWith(PART);
            if (inside && LIMIT.matcher(line).matches()) return i;
        }
        return -1;
    }
}
