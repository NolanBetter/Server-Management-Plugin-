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

/** Changes settings in the config.yml of Fight Bot, one line at a time, so everything else in it stays as it is. */
final class FightBots {
    /** A setting. The same key is used in several parts of that file, so the part matters. */
    enum Setting {
        /** How many bots there can be, where 0 is no limit. */
        MOST("performance", "max-bots"),
        /** Whether they come back after a restart. */
        COME_BACK("restart", "keep-bots");

        private final String part;
        private final Pattern line;

        Setting(String part, String key) {
            this.part = part + ":";
            line = Pattern.compile("(  " + key + ":\\s*)([\\w-]+)(.*)");
        }

        /** The line it is on, or -1. */
        int find(List<String> lines) {
            boolean inside = false;
            for (int i = 0; i < lines.size(); i++) {
                String text = lines.get(i);
                if (!text.isBlank() && !text.startsWith(" ") && !text.startsWith("#")) inside = text.startsWith(part);
                if (inside && line.matcher(text).matches()) return i;
            }
            return -1;
        }
    }

    private FightBots() {}

    static @Nullable Plugin plugin() {
        Plugin bots = Bukkit.getPluginManager().getPlugin("FightBot");
        return bots != null && bots.isEnabled() ? bots : null;
    }

    private static Path file(Plugin bots) {
        return bots.getDataFolder().toPath().resolve("config.yml");
    }

    /** Null if this version of Fight Bot doesn't have the setting. */
    static @Nullable String get(Plugin bots, Setting setting) throws IOException {
        List<String> lines = Files.readAllLines(file(bots));
        int at = setting.find(lines);
        if (at < 0) return null;
        Matcher line = setting.line.matcher(lines.get(at));
        return line.matches() ? line.group(2) : null;
    }

    /** Returns what it was before, or null if this version of Fight Bot doesn't have the setting. */
    static @Nullable String set(Plugin bots, Setting setting, String value) throws IOException {
        List<String> lines = new ArrayList<>(Files.readAllLines(file(bots)));
        int at = setting.find(lines);
        if (at < 0) return null;
        Matcher line = setting.line.matcher(lines.get(at));
        if (!line.matches()) return null;
        String before = line.group(2);
        if (!before.equals(value)) {
            lines.set(at, line.group(1) + value + line.group(3));
            Files.write(file(bots), lines);
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "fightbot reload");
        }
        return before;
    }
}
