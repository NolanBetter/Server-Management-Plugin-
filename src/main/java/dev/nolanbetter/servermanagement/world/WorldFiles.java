package dev.nolanbetter.servermanagement.world;

import io.papermc.paper.math.Position;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.WorldCreator;
import org.jspecify.annotations.Nullable;

/** Makes, loads and removes worlds, and knows where their files are. */
final class WorldFiles {
    static final class Failed extends Exception {
        Failed(String message) {
            super(message);
        }
    }

    /** The world's own identity. The server refuses to load two worlds that share it. */
    private static final Path IDENTITY = Path.of("data", "paper", "metadata.dat");
    private static final Set<String> NEVER_COPY = Set.of("session.lock");

    private WorldFiles() {}

    /** All worlds are folders next to the one of the overworld. */
    static Path folder(String name) {
        return WorldService.mainWorld().getWorldPath().resolveSibling(new WorldCreator(name).key().getKey());
    }

    static boolean exists(String name) {
        return Bukkit.getWorld(name) != null || Files.isDirectory(folder(name));
    }

    /**
     * Makes a new world. Minecraft normally looks for a good spawn while it does that, which freezes
     * the server for seconds, so it gets a fixed one instead.
     */
    static World generate(String name, WorldKind kind, String seed, boolean structures) throws Failed {
        WorldCreator creator = new WorldCreator(name)
            .environment(kind.environment)
            .type(kind.generator)
            .generateStructures(structures)
            .forcedSpawnPosition(Position.fine(0.5, 65, 0.5), 0, 0);
        if (!kind.generatorSettings.isEmpty()) creator.generatorSettings(kind.generatorSettings);
        if (!seed.isBlank()) creator.seed(seed(seed.strip()));
        return start(creator);
    }

    /** Words work as a seed too, the same way as in Minecraft. */
    static long seed(String text) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            return text.hashCode();
        }
    }

    /** Wakes up a world that is already there. Its type and seed are stored in the world itself. */
    static World load(String name, Environment environment, @Nullable String generator) throws Failed {
        World loaded = Bukkit.getWorld(name);
        if (loaded != null) return loaded;
        if (!Files.isDirectory(folder(name))) throw new Failed("The folder of " + name + " is gone");
        WorldCreator creator = new WorldCreator(name).environment(environment);
        if (generator != null) creator.generator(generator);
        return start(creator);
    }

    private static World start(WorldCreator creator) throws Failed {
        World world;
        try {
            world = creator.createWorld();
        } catch (RuntimeException e) {
            throw new Failed(e.toString());
        }
        if (world == null) throw new Failed("The server didn't accept " + creator.name());
        return world;
    }

    /** Puts a world to sleep. Fails while anybody is in it. */
    static boolean unload(String name, boolean save) {
        World world = Bukkit.getWorld(name);
        return world == null || Bukkit.unloadWorld(world, save);
    }

    /**
     * Takes the files of a sleeping world out of the way at once, so a new one can use its name.
     * Returns where they went, to delete them without holding up the server.
     */
    static Path discard(String name) throws IOException {
        Path folder = folder(name);
        if (!Files.exists(folder)) return folder;
        // World names never have a dot, so this can't be mistaken for one.
        Path bin = folder.resolveSibling(folder.getFileName() + ".deleted-" + System.currentTimeMillis());
        return Files.move(folder, bin);
    }

    /** Leftovers from a deletion that a restart got in the way of. */
    static void emptyBin() {
        try (var folders = Files.list(folder("x").getParent())) {
            for (Path path : folders.filter(path -> path.getFileName().toString().matches(".+\\.deleted-\\d+")).toList()) delete(path);
        } catch (IOException e) {
            // Tried again at the next start.
        }
    }

    static void delete(Path folder) throws IOException {
        if (!Files.exists(folder)) return;
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, @Nullable IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    static long size(Path folder) throws IOException {
        if (!Files.exists(folder)) return 0;
        try (var files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).mapToLong(file -> file.toFile().length()).sum();
        }
    }

    static void copy(Path from, Path to) throws IOException {
        try (var files = Files.walk(from)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                Path inside = from.relativize(file);
                if (inside.equals(IDENTITY) || NEVER_COPY.contains(file.getFileName().toString())) continue;
                Path target = to.resolve(inside);
                if (Files.isDirectory(file)) Files.createDirectories(target);
                else Files.copy(file, target);
            }
        }
    }
}
