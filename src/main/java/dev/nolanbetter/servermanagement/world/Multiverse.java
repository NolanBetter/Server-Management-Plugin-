package dev.nolanbetter.servermanagement.world;

import io.papermc.paper.math.Position;
import java.util.List;
import java.util.stream.Stream;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.WorldCreator;
import org.mvplugins.multiverse.core.MultiverseCoreApi;
import org.mvplugins.multiverse.core.world.LoadedMultiverseWorld;
import org.mvplugins.multiverse.core.world.MultiverseWorld;
import org.mvplugins.multiverse.core.world.WorldManager;
import org.mvplugins.multiverse.core.world.options.DeleteWorldOptions;
import org.mvplugins.multiverse.core.world.options.ImportWorldOptions;
import org.mvplugins.multiverse.core.world.options.LoadWorldOptions;
import org.mvplugins.multiverse.core.world.options.UnloadWorldOptions;

/** The only class that talks to Multiverse-Core, so the rest works without it being installed. */
final class Multiverse {
    static final class Failed extends Exception {
        Failed(String message) {
            super(message);
        }
    }

    private final WorldManager worlds = MultiverseCoreApi.get().getWorldManager();

    /** Every world, asleep or not. Multiverse's own list of all worlds forgets the ones that went to sleep. */
    List<String> names() {
        return Stream.concat(worlds.getLoadedWorlds().stream(), worlds.getUnloadedWorlds().stream())
            .map(MultiverseWorld::getName).distinct().toList();
    }

    boolean exists(String name) {
        return worlds.isWorld(name);
    }

    /**
     * Makes a world without Multiverse knowing about it yet. Both Minecraft and Multiverse look for a good
     * spawn when they make a world, which freezes the server for seconds, so a fixed one is given instead.
     */
    static World generate(String name, WorldKind kind, String seed, boolean structures) throws Failed {
        WorldCreator creator = new WorldCreator(name)
            .environment(kind.environment)
            .type(kind.generator)
            .generateStructures(structures)
            .forcedSpawnPosition(Position.fine(0.5, 65, 0.5), 0, 0);
        if (!kind.generatorSettings.isEmpty()) creator.generatorSettings(kind.generatorSettings);
        if (!seed.isBlank()) creator.seed(seed(seed.strip()));
        World world;
        try {
            world = creator.createWorld();
        } catch (RuntimeException e) {
            throw new Failed(e.toString());
        }
        if (world == null) throw new Failed("The server didn't make it");
        return world;
    }

    /** Words work as a seed too, the same way as in Minecraft. */
    static long seed(String text) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            return text.hashCode();
        }
    }

    /** Tells Multiverse about a world, once the chunks around its spawn are loaded. */
    void adopt(World world, WorldKind kind) throws Failed {
        ImportWorldOptions options = ImportWorldOptions.worldName(world.getName()).environment(kind.environment).useSpawnAdjust(false);
        if (!kind.generatorSettings.isEmpty()) options = options.generatorSettings(kind.generatorSettings);
        var attempt = worlds.importWorld(options);
        LoadedMultiverseWorld known = attempt.getOrNull();
        if (known == null) throw new Failed(attempt.getFailureMessage().formatted());
        // Only wake it up when somebody goes there, instead of every time the server starts.
        known.setAutoLoad(false);
    }

    /** Loads the world if it is asleep. */
    World load(String name) throws Failed {
        LoadedMultiverseWorld loaded = worlds.getLoadedWorld(name).getOrNull();
        if (loaded == null) {
            MultiverseWorld asleep = worlds.getUnloadedWorld(name).getOrNull();
            if (asleep == null) throw new Failed("Multiverse doesn't know " + name);
            var attempt = worlds.loadWorld(LoadWorldOptions.world(asleep));
            loaded = attempt.getOrNull();
            if (loaded == null) throw new Failed(attempt.getFailureMessage().formatted());
        }
        return bukkit(loaded);
    }

    boolean unload(String name) {
        LoadedMultiverseWorld loaded = worlds.getLoadedWorld(name).getOrNull();
        return loaded != null && worlds.unloadWorld(UnloadWorldOptions.world(loaded).saveBukkitWorld(true)).isSuccess();
    }

    void delete(String name) throws Failed {
        MultiverseWorld world = worlds.getWorld(name).getOrNull();
        if (world == null) return;
        load(name); // Multiverse can only delete the files of a loaded world
        var attempt = worlds.deleteWorld(DeleteWorldOptions.world(world));
        if (attempt.isFailure()) throw new Failed(attempt.getFailureMessage().formatted());
    }

    void save() {
        worlds.saveWorldsConfig();
    }

    /** Settings Multiverse would otherwise put back to its own values. */
    void apply(String name, WorldInfo info) {
        MultiverseWorld world = worlds.getWorld(name).getOrNull();
        if (world == null) return;
        world.setGameMode(info.gameMode);
        world.setDifficulty(info.difficulty);
        world.setPvp(info.pvp);
        world.setAllowWeather(info.weather);
        world.setAlias(name.equals(info.linkedName(Environment.NETHER)) ? info.title + " Nether"
            : name.equals(info.linkedName(Environment.THE_END)) ? info.title + " End" : info.title);
        world.setRespawnWorld(info.name);
    }

    GameMode gameMode(World bukkit) {
        MultiverseWorld world = worlds.getWorld(bukkit).getOrNull();
        return world == null ? GameMode.SURVIVAL : world.getGameMode();
    }

    Location spawn(World bukkit) {
        MultiverseWorld world = worlds.getWorld(bukkit).getOrNull();
        Location spawn = world == null ? bukkit.getSpawnLocation() : world.getSpawnLocation().clone();
        spawn.setWorld(bukkit);
        return spawn;
    }

    void setSpawn(World bukkit, Location spawn) {
        worlds.getWorld(bukkit).forEach(world -> world.setSpawnLocation(spawn));
        bukkit.setSpawnLocation(spawn);
    }

    private static World bukkit(LoadedMultiverseWorld world) throws Failed {
        World bukkit = world.getBukkitWorld().getOrNull();
        if (bukkit == null) throw new Failed("The world didn't load");
        return bukkit;
    }
}
