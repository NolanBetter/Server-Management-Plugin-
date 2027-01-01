package dev.nolanbetter.servermanagement.lag;

import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.Text;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.world.WorldUnloadEvent;

/** Pauses machines that move so much in one chunk that the server can't keep up. Normal farms and doors stay far below. */
final class MachineBrake implements Listener {
    /** The number is how often a chunk may do this in one second. */
    private enum Machine {
        PISTONS("pistons", 1000), REDSTONE("redstone", 8000), DISPENSERS("dispensers", 500);

        final String title;
        final int perSecond;

        Machine(String title, int perSecond) {
            this.title = title;
            this.perSecond = perSecond;
        }
    }

    /** What happened in one chunk during this second. */
    private static final class Spot {
        final World world;
        final long key;
        final int[] count = new int[Machine.values().length];
        /** For how many seconds in a row it has been too much. */
        final int[] hot = new int[Machine.values().length];
        int pausedSeconds;
        Location last;

        Spot(World world, long key) {
            this.world = world;
            this.key = key;
        }
    }

    /** One big farm going off is fine, so only what keeps going for this long gets paused. */
    private static final int SECONDS_TOO_HOT = 3, PAUSE_SECONDS = 30;
    /** While the server struggles, this many times less is already too much. */
    private static final int STRICTER_WHEN_BUSY = 5;
    private static final double EARSHOT = 64;

    private final ServerManagement plugin;
    private final LagService lag;
    private final Map<UUID, Map<Long, Spot>> spots = new HashMap<>();
    /** Machines do lots of things in the same chunk in a row, so this saves most of the looking up. */
    private Spot latest;

    MachineBrake(ServerManagement plugin, LagService lag) {
        this.plugin = plugin;
        this.lag = lag;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onExtend(BlockPistonExtendEvent event) {
        if (isPaused(event.getBlock(), Machine.PISTONS)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onRetract(BlockPistonRetractEvent event) {
        if (isPaused(event.getBlock(), Machine.PISTONS)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onDispense(BlockDispenseEvent event) {
        if (isPaused(event.getBlock(), Machine.DISPENSERS)) event.setCancelled(true);
    }

    /** Happens very often, so this has to stay quick. */
    @EventHandler(priority = EventPriority.HIGHEST)
    void onRedstone(BlockRedstoneEvent event) {
        // Turning off always works, otherwise doors and lamps would stay on.
        if (isPaused(event.getBlock(), Machine.REDSTONE) && event.getNewCurrent() > event.getOldCurrent()) event.setNewCurrent(event.getOldCurrent());
    }

    private boolean isPaused(Block block, Machine machine) {
        if (!lag.stopsMachines()) return false;
        long key = Chunk.getChunkKey(block.getX() >> 4, block.getZ() >> 4);
        Spot spot = latest;
        if (spot == null || spot.key != key || spot.world != block.getWorld()) {
            World world = block.getWorld();
            spot = latest = spots.computeIfAbsent(world.getUID(), id -> new HashMap<>()).computeIfAbsent(key, unused -> new Spot(world, key));
        }
        if (spot.count[machine.ordinal()]++ == 0) spot.last = block.getLocation();
        return spot.pausedSeconds > 0;
    }

    void everySecond() {
        int divide = lag.isStruggling() ? STRICTER_WHEN_BUSY : 1;
        for (Map<Long, Spot> world : spots.values()) {
            world.values().removeIf(spot -> {
                boolean quiet = true;
                if (spot.pausedSeconds > 0) spot.pausedSeconds--;
                for (Machine machine : Machine.values()) {
                    int i = machine.ordinal();
                    boolean tooMuch = spot.count[i] > machine.perSecond / divide;
                    spot.hot[i] = tooMuch ? spot.hot[i] + 1 : 0;
                    if (spot.hot[i] >= SECONDS_TOO_HOT && spot.pausedSeconds == 0) pause(spot, machine);
                    quiet &= spot.count[i] == 0;
                    spot.count[i] = 0;
                }
                return quiet && spot.pausedSeconds == 0;
            });
        }
        latest = null;
    }

    private void pause(Spot spot, Machine machine) {
        spot.pausedSeconds = PAUSE_SECONDS;
        plugin.denyLag("machine:" + spot.world.getName() + spot.key, "Paused a machine with " + machine.title + " at " + lag.where(spot.last)
            + ", because it slowed the server down");
        for (Player player : spot.world.getNearbyPlayers(spot.last, EARSHOT)) {
            player.sendMessage(Text.bad("The " + machine.title + " here are paused for " + PAUSE_SECONDS + " seconds, because they slowed the server down."));
        }
    }

    @EventHandler
    void onUnload(WorldUnloadEvent event) {
        spots.remove(event.getWorld().getUID());
        latest = null;
    }

    void forget() {
        spots.clear();
        latest = null;
    }
}
