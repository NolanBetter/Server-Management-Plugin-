package dev.nolanbetter.servermanagement.world;

import dev.nolanbetter.servermanagement.ServerManagement;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Location;
import org.bukkit.World;
import org.jspecify.annotations.Nullable;

/** Pictures of what each world's spawn looks like, kept as PNG files so they can also be swapped for your own. */
public final class SpawnPhotos {
    /** How many chunks around the spawn are in the picture. */
    static final int CHUNKS = 5;
    private static final int WIDTH = 128, HEIGHT = 72;

    /** Colours row by row, 0xRRGGBB. */
    public record Photo(int width, int height, int[] pixels) {}

    private final ServerManagement plugin;
    private final File folder;
    private final Map<String, BufferedImage> images = new HashMap<>();
    private final Map<String, Photo> scaled = new HashMap<>();
    private final Set<String> busy = new HashSet<>();

    SpawnPhotos(ServerManagement plugin) {
        this.plugin = plugin;
        this.folder = new File(plugin.getDataFolder(), "photos");
    }

    private File file(WorldInfo info) {
        return new File(folder, info.name.replaceAll("[^A-Za-z0-9_-]", "_") + ".png");
    }

    public boolean has(WorldInfo info) {
        return image(info) != null;
    }

    public boolean isBusy(WorldInfo info) {
        return busy.contains(info.name);
    }

    /** The picture at this size, or null if there is none yet. */
    public @Nullable Photo get(WorldInfo info, int width, int height) {
        BufferedImage image = image(info);
        return image == null ? null : scaled.computeIfAbsent(info.name + " " + width, key -> shrink(image, width, height));
    }

    private @Nullable BufferedImage image(WorldInfo info) {
        if (images.containsKey(info.name)) return images.get(info.name);
        BufferedImage image = null;
        File file = file(info);
        if (file.isFile()) {
            try {
                image = ImageIO.read(file);
            } catch (IOException e) {
                plugin.getLogger().warning("Could not read " + file.getName() + ": " + e.getMessage());
            }
        }
        images.put(info.name, image);
        return image;
    }

    void forget(WorldInfo info) {
        images.remove(info.name);
        scaled.keySet().removeIf(key -> key.startsWith(info.name + " "));
        if (file(info).delete()) plugin.getLogger().fine("Removed the photo of " + info.title);
    }

    /** For a copied world, which looks the same. */
    void copy(WorldInfo from, WorldInfo to) {
        try {
            if (file(from).isFile()) java.nio.file.Files.copy(file(from).toPath(), file(to).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not copy the photo of " + from.title + ": " + e.getMessage());
        }
        images.remove(to.name);
    }

    /** Loads the chunks around the spawn, then draws the picture without holding up the server. */
    void take(WorldInfo info, Location spawn) {
        if (!busy.add(info.name)) return;
        World world = spawn.getWorld();
        int middleX = spawn.getBlockX() >> 4, middleZ = spawn.getBlockZ() >> 4;
        List<CompletableFuture<Chunk>> chunks = new ArrayList<>();
        for (int x = -CHUNKS; x <= CHUNKS; x++) {
            for (int z = -CHUNKS; z <= CHUNKS; z++) chunks.add(world.getChunkAtAsync(middleX + x, middleZ + z));
        }
        CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new))
            .thenApplyAsync(done -> {
                Map<Long, ChunkSnapshot> snapshots = new HashMap<>();
                for (CompletableFuture<Chunk> chunk : chunks) {
                    Chunk loaded = chunk.join();
                    snapshots.put(PhotoCamera.key(loaded.getX(), loaded.getZ()), loaded.getChunkSnapshot(false, false, false));
                }
                Location spot = world.getEnvironment() == World.Environment.NETHER ? SafeSpot.near(spawn) : spawn; // not from the roof
                return new PhotoCamera(snapshots, world.getEnvironment(), world.getMinHeight(), world.getMaxHeight(), spot);
            }, Bukkit.getScheduler().getMainThreadExecutor(plugin))
            .thenApplyAsync(camera -> save(info, camera.shoot(WIDTH, HEIGHT)))
            .whenCompleteAsync((image, error) -> {
                busy.remove(info.name);
                if (error != null) {
                    plugin.getLogger().warning("Could not take a photo of " + info.title + ": " + error);
                    return;
                }
                images.put(info.name, image);
                scaled.keySet().removeIf(key -> key.startsWith(info.name + " "));
            }, Bukkit.getScheduler().getMainThreadExecutor(plugin));
    }

    private BufferedImage save(WorldInfo info, int[] pixels) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, WIDTH, HEIGHT, pixels, 0, WIDTH);
        try {
            if (folder.isDirectory() || folder.mkdirs()) ImageIO.write(image, "png", file(info));
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save the photo of " + info.title + ": " + e.getMessage());
        }
        return image;
    }

    /** Averages the pixels, and rounds colours a little so neighbours that look the same are sent as one. */
    private static Photo shrink(BufferedImage image, int width, int height) {
        int[] pixels = new int[width * height];
        // Cut off the top and bottom or the sides to get the right shape.
        int shapeWidth = Math.min(image.getWidth(), image.getHeight() * width / height);
        int shapeHeight = Math.min(image.getHeight(), image.getWidth() * height / width);
        int left = (image.getWidth() - shapeWidth) / 2, above = (image.getHeight() - shapeHeight) / 2;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int fromX = left + x * shapeWidth / width, toX = Math.max(fromX + 1, left + (x + 1) * shapeWidth / width);
                int fromY = above + y * shapeHeight / height, toY = Math.max(fromY + 1, above + (y + 1) * shapeHeight / height);
                int red = 0, green = 0, blue = 0, count = 0;
                for (int py = fromY; py < toY; py++) {
                    for (int px = fromX; px < toX; px++) {
                        int color = image.getRGB(px, py);
                        red += color >> 16 & 255;
                        green += color >> 8 & 255;
                        blue += color & 255;
                        count++;
                    }
                }
                pixels[y * width + x] = (red / count << 16 | green / count << 8 | blue / count) & 0xF8F8F8;
            }
        }
        return new Photo(width, height, pixels);
    }
}
