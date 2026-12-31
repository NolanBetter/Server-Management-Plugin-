package dev.nolanbetter.servermanagement.world;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.World.Environment;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jspecify.annotations.Nullable;

/** Reads the list of worlds that Multiverse-Core kept, without needing Multiverse itself. */
final class MultiverseWorlds {
    /**
     * @param spawn x, y, z, yaw and pitch with spaces in between, or null if it has none
     */
    record Entry(String name, String title, Environment environment, GameMode gameMode, Difficulty difficulty,
                 @Nullable String generator, @Nullable String spawn) {
        WorldInfo toWorld() {
            WorldInfo info = new WorldInfo(name, title);
            info.environment = environment;
            info.gameMode = gameMode;
            info.difficulty = difficulty;
            info.generator = generator;
            info.importedSpawn = spawn;
            return info;
        }
    }

    private MultiverseWorlds() {}

    static List<Entry> read(File file, Logger logger) {
        try {
            return read(Files.readString(file.toPath()));
        } catch (IOException | InvalidConfigurationException e) {
            logger.warning("Could not read the worlds from Multiverse: " + e.getMessage());
            return List.of();
        }
    }

    static List<Entry> read(String text) throws InvalidConfigurationException {
        YamlConfiguration data = new YamlConfiguration();
        // These lines name classes of Multiverse, which can't be read once it is gone.
        data.loadFromString(text.replaceAll("(?m)^\\s*==:.*\\R", ""));
        ConfigurationSection worlds = data.isConfigurationSection("worlds") ? data.getConfigurationSection("worlds") : data;
        List<Entry> entries = new ArrayList<>();
        for (String key : worlds.getKeys(false)) {
            ConfigurationSection world = worlds.getConfigurationSection(key);
            if (world == null) continue;
            String name = world.getString("read-only.legacy-world-name", key.substring(key.indexOf(':') + 1));
            String alias = world.getString("alias", "").replaceAll("[&§][0-9a-fk-orA-FK-OR]", "").strip();
            String generator = world.getString("generator", "");
            entries.add(new Entry(name, alias.isEmpty() ? title(name) : alias.substring(0, Math.min(24, alias.length())),
                read(Environment.class, world.getString("read-only.environment", world.getString("environment")), Environment.NORMAL),
                read(GameMode.class, world.getString("gamemode"), GameMode.SURVIVAL),
                read(Difficulty.class, world.getString("difficulty"), Difficulty.NORMAL),
                generator.isBlank() || generator.startsWith("@") ? null : generator, spawn(world.getConfigurationSection("spawn-location"))));
        }
        return entries;
    }

    /** "sky_castle" becomes "Sky Castle". */
    private static String title(String name) {
        StringBuilder title = new StringBuilder();
        for (String word : name.split("[_ -]+")) {
            if (word.isEmpty()) continue;
            if (!title.isEmpty()) title.append(' ');
            title.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return title.substring(0, Math.min(24, title.length()));
    }

    private static @Nullable String spawn(@Nullable ConfigurationSection spawn) {
        if (spawn == null || !spawn.contains("x") || !spawn.contains("y") || !spawn.contains("z")) return null;
        return spawn.getDouble("x") + " " + spawn.getDouble("y") + " " + spawn.getDouble("z") + " "
            + spawn.getDouble("yaw") + " " + spawn.getDouble("pitch");
    }

    private static <E extends Enum<E>> E read(Class<E> type, @Nullable String text, E fallback) {
        try {
            return text == null ? fallback : Enum.valueOf(type, text.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
