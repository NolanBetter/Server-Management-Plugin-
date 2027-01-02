package dev.nolanbetter.servermanagement.lag;

import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.Text;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Villager;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.vehicle.VehicleCreateEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.jspecify.annotations.Nullable;

/** Keeps entities from piling up, no matter if they are placed, summoned, dispensed or pushed together. */
final class CrowdControl implements Listener {
    /** How many there are in a world. Counted again every few seconds, and kept up to date in between. */
    private static final class Tally {
        final int[] world = new int[Crowd.values().length];
        final Map<Long, int[]> chunks = new HashMap<>();

        int[] chunk(long key) {
            return chunks.computeIfAbsent(key, unused -> new int[Crowd.values().length]);
        }
    }

    /** A chunk with a lot of one kind, for the list in the menu. */
    record Pile(World world, int chunkX, int chunkZ, Crowd kind, int count) {}

    /** The ones that make room may go a bit over their limit, so they aren't cleared for every single arrow. */
    private static final double SLACK = 1.25;

    /** Pets, villagers and things with a name are the last to go, and otherwise the newest go first. */
    private static final Comparator<Entity> LEAST_MISSED = Comparator.comparing(CrowdControl::isPrecious).thenComparing(Entity::getTicksLived);
    private static final Comparator<Entity> OLDEST = Comparator.comparing(Entity::getTicksLived).reversed();

    private final ServerManagement plugin;
    private final LagService lag;
    private final Map<UUID, Tally> tallies = new HashMap<>();

    CrowdControl(ServerManagement plugin, LagService lag) {
        this.plugin = plugin;
        this.lag = lag;
    }

    // ---- something new appears ----

    /** Everything that isn't a boat or minecart comes by here, also when a command, a dispenser or a plugin makes it. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    void onSpawn(EntitySpawnEvent event) {
        add(event.getEntity(), event.getLocation(), event);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    void onVehicle(VehicleCreateEvent event) {
        add(event.getVehicle(), event.getVehicle().getLocation(), event);
    }

    private void add(Entity entity, Location at, Cancellable event) {
        Crowd kind = Crowd.of(entity);
        if (kind == null) return;
        if (isFull(kind, at) && kind.makesRoom()) {
            makeRoom(kind, at);
        } else if (isFull(kind, at)) {
            event.setCancelled(true);
            // Animals and monsters run into their limit by themselves, so that is nothing to worry the owner with.
            if (kind != Crowd.MOBS) plugin.denyLag("full:" + kind + at.getWorld().getName() + at.getChunk().getChunkKey(),
                "Too many " + kind.title + " at " + lag.where(at) + ", so no more can be added");
            return;
        }
        Tally tally = tally(at.getWorld());
        tally.world[kind.ordinal()]++;
        tally.chunk(Chunk.getChunkKey(at))[kind.ordinal()]++;
    }

    private boolean isFull(Crowd kind, Location at) {
        Limits limits = lag.limits();
        if (limits == Limits.OFF) return false;
        double room = kind.makesRoom() ? SLACK : 1;
        Tally tally = tally(at.getWorld());
        int[] chunk = tally.chunks.get(Chunk.getChunkKey(at));
        return tally.world[kind.ordinal()] >= limits.perWorld(kind) * room || chunk != null && chunk[kind.ordinal()] >= limits.perChunk(kind) * room;
    }

    /** A machine can shoot hundreds of snowballs a second, so this can't wait until they are counted again. */
    private void makeRoom(Crowd kind, Location at) {
        World world = at.getWorld();
        Limits limits = lag.limits();
        long key = Chunk.getChunkKey(at);
        Tally tally = tally(world);
        int[] chunk = tally.chunk(key);
        int i = kind.ordinal();
        if (chunk[i] >= limits.perChunk(kind) * SLACK) {
            List<Entity> pile = Arrays.stream(at.getChunk().getEntities()).filter(entity -> Crowd.of(entity) == kind).toList();
            thin(kind, limits.perChunk(kind), pile, world);
            int left = Math.min(pile.size(), limits.perChunk(kind));
            tally.world[i] -= chunk[i] - left;
            chunk[i] = left;
        }
        if (tally.world[i] >= limits.perWorld(kind) * SLACK) {
            thin(kind, limits.perWorld(kind), world.getEntities().stream().filter(entity -> Crowd.of(entity) == kind).toList(), world);
            tallies.put(world.getUID(), count(world.getEntities()));
        }
    }

    private Tally tally(World world) {
        return tallies.computeIfAbsent(world.getUID(), id -> count(world.getEntities()));
    }

    // ---- a player does it by hand, so they get to hear why it doesn't work ----

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onPlace(EntityPlaceEvent event) {
        refuse(event.getPlayer(), event.getEntity(), event.getEntity().getLocation(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onHang(HangingPlaceEvent event) {
        refuse(event.getPlayer(), event.getEntity(), event.getEntity().getLocation(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onBreed(EntityBreedEvent event) {
        refuse(event.getBreeder() instanceof Player player ? player : null, event.getEntity(), event.getMother().getLocation(), event);
    }

    private void refuse(@Nullable Player player, Entity entity, Location at, Cancellable event) {
        Crowd kind = Crowd.of(entity);
        if (kind == null || !isFull(kind, at)) return;
        event.setCancelled(true);
        if (player == null) return;
        player.sendActionBar(Text.bad("There are too many " + kind.title + " here already"));
        if (kind != Crowd.MOBS) plugin.denyLag("place:" + player.getUniqueId() + kind, player.getName(),
            "tried to add more " + kind.title + " at " + lag.where(at));
    }

    /** Sand that can't fall stays where it is, instead of disappearing. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onFall(EntityChangeBlockEvent event) {
        if (event.getEntity() instanceof FallingBlock && event.getTo().isAir() && isFull(Crowd.FALLING_BLOCKS, event.getBlock().getLocation())) {
            event.setCancelled(true);
        }
    }

    // ---- counting, and taking away what is too much ----

    /** A chunk that was filled up before this rule, or while the limits were off, gets cleared before it can do harm. */
    @EventHandler
    void onLoad(EntitiesLoadEvent event) {
        List<Entity> entities = event.getEntities();
        if (lag.limits() == Limits.OFF || entities.size() < Crowd.MINECARTS.perChunk / 2) return;
        thin(event.getWorld(), entities, count(entities));
    }

    @EventHandler
    void onUnload(WorldUnloadEvent event) {
        tallies.remove(event.getWorld().getUID());
    }

    void countEverything() {
        for (World world : Bukkit.getWorlds()) {
            List<Entity> entities = world.getEntities();
            Tally tally = count(entities);
            if (lag.limits() != Limits.OFF && thin(world, entities, tally)) tally = count(world.getEntities());
            tallies.put(world.getUID(), tally);
        }
    }

    private static Tally count(Collection<Entity> entities) {
        Tally tally = new Tally();
        for (Entity entity : entities) {
            Crowd kind = Crowd.of(entity);
            if (kind == null) continue;
            tally.world[kind.ordinal()]++;
            tally.chunk(chunkOf(entity))[kind.ordinal()]++;
        }
        return tally;
    }

    private boolean thin(World world, Collection<Entity> entities, Tally tally) {
        Limits limits = lag.limits();
        boolean removed = false;
        for (Crowd kind : Crowd.values()) {
            int perChunk = limits.perChunk(kind), perWorld = limits.perWorld(kind);
            List<Long> full = new ArrayList<>();
            tally.chunks.forEach((key, counts) -> {
                if (counts[kind.ordinal()] > limits.tooMany(kind, perChunk)) full.add(key);
            });
            for (long key : full) {
                removed |= thin(kind, perChunk, entities.stream().filter(entity -> chunkOf(entity) == key && Crowd.of(entity) == kind).toList(), world);
            }
            if (tally.world[kind.ordinal()] > limits.tooMany(kind, perWorld)) {
                removed |= thin(kind, perWorld, entities.stream().filter(entity -> !entity.isDead() && Crowd.of(entity) == kind).toList(), world);
            }
        }
        return removed;
    }

    private boolean thin(Crowd kind, int keep, List<Entity> pile, World world) {
        int extra = pile.size() - keep;
        if (extra <= 0) return false;
        Location at = pile.getFirst().getLocation();
        pile.stream().sorted(kind.makesRoom() ? OLDEST : LEAST_MISSED).limit(extra).forEach(Entity::remove);
        // Old arrows are cleared all the time during a big fight, and items can lie around in lots of chunks.
        if (kind != Crowd.PROJECTILES) plugin.denyLag("thin:" + kind + world.getName() + (kind == Crowd.ITEMS ? "" : Chunk.getChunkKey(at)),
            "Removed " + extra + " of " + pile.size() + " " + kind.title + " at " + lag.where(at) + ", because that many slow the server down");
        return true;
    }

    private static long chunkOf(Entity entity) {
        return Chunk.getChunkKey(entity.getLocation());
    }

    private static boolean isPrecious(Entity entity) {
        return entity.customName() != null || entity instanceof Villager || entity instanceof Tameable pet && pet.isTamed();
    }

    // ---- for the menu ----

    /** The fullest chunks, compared to what is allowed there. */
    List<Pile> piles(int most) {
        List<Pile> piles = new ArrayList<>();
        for (World world : Bukkit.getWorlds()) {
            Tally tally = tallies.get(world.getUID());
            if (tally == null) continue;
            tally.chunks.forEach((key, counts) -> {
                for (Crowd kind : Crowd.values()) {
                    int count = counts[kind.ordinal()];
                    if (count * 4 >= kind.perChunk) piles.add(new Pile(world, (int) (long) key, (int) (key >> 32), kind, count));
                }
            });
        }
        piles.sort(Comparator.<Pile>comparingDouble(pile -> (double) pile.count() / pile.kind().perChunk).reversed());
        return piles.subList(0, Math.min(most, piles.size()));
    }

    /** Takes away everything of these kinds in every world that is awake. Returns how many that were. */
    int clear(Collection<Crowd> kinds) {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                Crowd kind = Crowd.of(entity);
                if (kind == null || !kinds.contains(kind) || kind == Crowd.MOBS && isPrecious(entity)) continue;
                entity.remove();
                removed++;
            }
        }
        countEverything();
        return removed;
    }

    Map<Crowd, Integer> totals() {
        Map<Crowd, Integer> totals = new EnumMap<>(Crowd.class);
        for (Tally tally : tallies.values()) {
            for (Crowd kind : Crowd.values()) totals.merge(kind, tally.world[kind.ordinal()], Integer::sum);
        }
        return totals;
    }
}
