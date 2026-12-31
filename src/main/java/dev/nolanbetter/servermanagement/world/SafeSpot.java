package dev.nolanbetter.servermanagement.world;

import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

/** Finds a place to stand close to a spawn point, so nobody arrives in lava, a wall or thin air. */
final class SafeSpot {
    private static final int RADIUS = 24;

    private SafeSpot() {}

    static Location near(Location wanted) {
        World world = wanted.getWorld();
        // The Nether roof counts as solid ground, but nobody wants to arrive on top of it.
        boolean roof = world.getEnvironment() == Environment.NETHER && wanted.getY() >= world.getLogicalHeight() - 6;
        if (!roof && isSafe(wanted.getBlock())) return wanted;

        for (int ring = 0; ring <= RADIUS; ring++) {
            for (int x = -ring; x <= ring; x++) {
                for (int z = -ring; z <= ring; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != ring) continue;
                    Block block = column(world, wanted.getBlockX() + x, wanted.getBlockZ() + z);
                    if (block != null) return stand(block, wanted);
                }
            }
        }
        if (world.getEnvironment() == Environment.THE_END) return endPlatform(world);
        // Nothing but lava or empty sky around: make a small place to stand.
        Block feet = roof ? world.getBlockAt(wanted.getBlockX(), 64, wanted.getBlockZ()) : wanted.getBlock();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                feet.getRelative(x, -1, z).setType(Material.STONE);
                feet.getRelative(x, 0, z).setType(Material.AIR);
                feet.getRelative(x, 1, z).setType(Material.AIR);
            }
        }
        return stand(feet, wanted);
    }

    /** Whether somebody standing here would be stuck in a wall. */
    static boolean isInsideBlocks(Location spot) {
        Block feet = spot.getBlock();
        return !feet.isPassable() && feet.getBoundingBox().getMaxY() > spot.getY() + 0.01 || !feet.getRelative(BlockFace.UP).isPassable();
    }

    private static @org.jspecify.annotations.Nullable Block column(World world, int x, int z) {
        if (world.getEnvironment() != Environment.NETHER) {
            Block top = world.getHighestBlockAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES).getRelative(BlockFace.UP);
            return isSafe(top) ? top : null;
        }
        for (int y = world.getLogicalHeight() - 12; y > 31; y--) {
            Block block = world.getBlockAt(x, y, z);
            if (isSafe(block)) return block;
        }
        return null;
    }

    private static boolean isSafe(Block feet) {
        Block floor = feet.getRelative(BlockFace.DOWN);
        return floor.isSolid() && floor.getType() != Material.MAGMA_BLOCK && floor.getType() != Material.CACTUS
            && isFree(feet) && isFree(feet.getRelative(BlockFace.UP));
    }

    private static boolean isFree(Block block) {
        return block.isPassable() && !block.isLiquid() && block.getType() != Material.FIRE && block.getType() != Material.SOUL_FIRE
            && block.getType() != Material.POWDER_SNOW;
    }

    private static Location stand(Block feet, Location facing) {
        Location spot = feet.getLocation().add(0.5, 0, 0.5);
        spot.setYaw(facing.getYaw());
        return spot;
    }

    /** The obsidian platform, made new the way Minecraft does each time somebody arrives. */
    static Location endPlatform(World end) {
        for (int x = 98; x <= 102; x++) {
            for (int z = -2; z <= 2; z++) {
                end.getBlockAt(x, 48, z).setType(Material.OBSIDIAN);
                for (int y = 49; y <= 51; y++) end.getBlockAt(x, y, z).setType(Material.AIR);
            }
        }
        return new Location(end, 100.5, 49, 0.5, 90, 0);
    }
}
