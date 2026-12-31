package dev.nolanbetter.servermanagement.world;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World.Environment;
import org.bukkit.block.data.BlockData;

/** Draws a picture of saved chunks by following a line from the camera through every pixel. Safe off the main thread. */
final class PhotoCamera {
    private static final double FAR = SpawnPhotos.CHUNKS * 16;
    /** Height of the picture one block away from the camera. */
    private static final double ZOOM = 1.15;

    private final Map<Long, ChunkSnapshot> chunks;
    private final Environment environment;
    private final int bottom, top;
    private final double spawnX, spawnY, spawnZ;

    private double x, y, z, yaw, pitch;

    PhotoCamera(Map<Long, ChunkSnapshot> chunks, Environment environment, int bottom, int top, Location spawn) {
        this.chunks = chunks;
        this.environment = environment;
        this.bottom = bottom;
        this.top = top;
        spawnX = spawn.getX();
        spawnY = spawn.getY() + 1.6;
        spawnZ = spawn.getZ();
    }

    static long key(int chunkX, int chunkZ) {
        return (long) chunkX << 32 | chunkZ & 0xFFFFFFFFL;
    }

    int[] shoot(int width, int height) {
        findBestView();
        return draw(width, height);
    }

    /** Tries looking down at the spawn from eight sides, and from the spawn itself if it is indoors. */
    private void findBestView() {
        double best = -1, bestYaw = 0;
        boolean fromAbove = false;
        for (boolean above : new boolean[] {true, false}) {
            if (best >= 0) break;
            for (int side = 0; side < 8; side++) {
                aim(side * Math.PI / 4, above);
                if (above && !reaches(spawnX, spawnY, spawnZ)) continue;
                double score = score();
                if (score <= best) continue;
                best = score;
                bestYaw = yaw;
                fromAbove = above;
            }
        }
        aim(bestYaw, fromAbove);
    }

    private void aim(double toYaw, boolean above) {
        yaw = toYaw;
        pitch = above ? 0.42 : 0.12;
        x = spawnX + (above ? Math.sin(yaw) * 16 : 0);
        y = spawnY + (above ? 9 : 0);
        z = spawnZ - (above ? Math.cos(yaw) * 16 : 0);
    }

    /** Whether there is nothing between the camera and this point. */
    private boolean reaches(double toX, double toY, double toZ) {
        double dx = toX - x, dy = toY - y, dz = toZ - z;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        for (double at = 0; at < length; at += 0.5) {
            BlockData block = block(floor(x + dx * at / length), floor(y + dy * at / length), floor(z + dz * at / length));
            if (block != null && isSolid(block)) return false;
        }
        return true;
    }

    /** A good view has lots of different colours, and isn't all sky or a wall right in front. */
    private double score() {
        int width = 16, height = 9;
        Set<Integer> colors = new HashSet<>();
        int ground = 0;
        for (int py = 0; py < height; py++) {
            for (int px = 0; px < width; px++) {
                Hit hit = trace(px + 0.5, py + 0.5, width, height);
                if (hit.distance >= FAR) continue;
                if (hit.distance < 3) return 0;
                ground++;
                colors.add(hit.color & 0xF0F0F0);
            }
        }
        double covered = ground / (double) (width * height);
        return colors.size() + 40 * (1 - Math.abs(covered - 0.72));
    }

    private int[] draw(int width, int height) {
        int[] pixels = new int[width * height];
        for (int py = 0; py < height; py++) {
            for (int px = 0; px < width; px++) {
                Hit hit = trace(px + 0.5, py + 0.5, width, height);
                double haze = Math.clamp((hit.distance / FAR - 0.55) / 0.45, 0, 1);
                pixels[py * width + px] = mix(hit.color, sky(py + 0.5, height), haze * haze);
            }
        }
        return pixels;
    }

    private record Hit(int color, double distance) {}

    /** Steps from block to block along the line through one pixel until it hits something. */
    private Hit trace(double px, double py, int width, int height) {
        double right = (px / width - 0.5) * ZOOM * width / height, up = (0.5 - py / height) * ZOOM;
        double forward = Math.cos(pitch) + up * Math.sin(pitch), dy = up * Math.cos(pitch) - Math.sin(pitch);
        double dx = -Math.sin(yaw) * forward - Math.cos(yaw) * right, dz = Math.cos(yaw) * forward - Math.sin(yaw) * right;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= length;
        dy /= length;
        dz /= length;

        int bx = floor(x), by = floor(y), bz = floor(z);
        int stepX = dx > 0 ? 1 : -1, stepY = dy > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
        double nextX = toEdge(x, dx), nextY = toEdge(y, dy), nextZ = toEdge(z, dz);
        double perX = Math.abs(1 / dx), perY = Math.abs(1 / dy), perZ = Math.abs(1 / dz);
        double distance = 0;
        int side = 1;
        int water = 0;
        double waterAt = 0;
        while (distance < FAR) {
            BlockData block = block(bx, by, bz);
            if (block != null) {
                if (block.getMaterial() == Material.WATER) {
                    if (water == 0) {
                        water = shade(color(block), side, bx, by, bz);
                        waterAt = distance;
                    }
                } else if (isSolid(block) || block.getMaterial() == Material.LAVA) {
                    BlockData above = side == 1 && stepY < 0 ? block(bx, by + 1, bz) : null;
                    boolean snowy = above != null && above.getMaterial() == Material.SNOW;
                    int color = shade(snowy ? 0xF4F8FC : color(block), side, bx, by, bz);
                    if (water == 0) return new Hit(color, distance);
                    return new Hit(mix(color, water, Math.min(0.92, 0.55 + (distance - waterAt) * 0.08)), waterAt);
                }
            }
            if (nextX < nextY && nextX < nextZ) {
                distance = nextX;
                nextX += perX;
                bx += stepX;
                side = 0;
            } else if (nextY < nextZ) {
                distance = nextY;
                nextY += perY;
                by += stepY;
                side = 1;
                if (by < bottom && stepY < 0 || by > top && stepY > 0) break;
            } else {
                distance = nextZ;
                nextZ += perZ;
                bz += stepZ;
                side = 2;
            }
        }
        return water == 0 ? new Hit(sky(py, height), FAR) : new Hit(water, waterAt);
    }

    private static double toEdge(double at, double direction) {
        if (direction == 0) return Double.MAX_VALUE;
        double inside = at - Math.floor(at);
        return (direction > 0 ? 1 - inside : inside) / Math.abs(direction);
    }

    private @org.jspecify.annotations.Nullable BlockData block(int bx, int by, int bz) {
        if (by < bottom || by >= top) return null;
        ChunkSnapshot chunk = chunks.get(key(bx >> 4, bz >> 4));
        return chunk == null || chunk.isSectionEmpty(by - bottom >> 4) ? null : chunk.getBlockData(bx & 15, by, bz & 15);
    }

    /** Leaves out grass, flowers and torches, which would look like big blocks. */
    private static boolean isSolid(BlockData block) {
        Material type = block.getMaterial();
        return type.isCollidable() && !type.isAir() && block.getMapColor().asARGB() != 0 && color(block) != 0;
    }

    private static int color(BlockData block) {
        Color color = block.getMapColor();
        return color.asRGB();
    }

    /** Darker sides, and a tiny difference between blocks so big areas don't look flat. */
    private static int shade(int color, int side, int bx, int by, int bz) {
        long noise = (bx * 73428767L ^ by * 912931L ^ bz * 42317861L) * 0x9E3779B97F4A7C15L >>> 60;
        double light = (side == 1 ? 1 : side == 0 ? 0.68 : 0.82) * (0.94 + noise * 0.008);
        return (int) Math.min(255, (color >> 16 & 255) * light) << 16
            | (int) Math.min(255, (color >> 8 & 255) * light) << 8
            | (int) Math.min(255, (color & 255) * light);
    }

    private int sky(double py, int height) {
        return switch (environment) {
            case NETHER -> 0x3A0C0A;
            case THE_END -> 0x15101F;
            default -> mix(0x6FA2F5, 0xC4DBFF, Math.clamp(py / height * 1.6, 0, 1));
        };
    }

    private static int mix(int from, int to, double amount) {
        int color = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            color |= (int) ((from >> shift & 255) * (1 - amount) + (to >> shift & 255) * amount) << shift;
        }
        return color;
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }
}
