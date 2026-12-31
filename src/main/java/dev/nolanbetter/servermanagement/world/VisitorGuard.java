package dev.nolanbetter.servermanagement.world;

import dev.nolanbetter.servermanagement.Text;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.jspecify.annotations.Nullable;

/** Keeps visitors from changing a friend's world unless its creator lets them build. */
final class VisitorGuard implements Listener {
    private final WorldService worlds;

    VisitorGuard(WorldService worlds) {
        this.worlds = worlds;
    }

    private boolean onlyLooking(Player player) {
        WorldInfo info = worlds.of(player.getWorld());
        return info.isFriendWorld() && !worlds.role(player.getUniqueId(), info).includes(Role.BUILD);
    }

    private void stop(@Nullable Player player, Cancellable event) {
        if (player == null || !onlyLooking(player)) return;
        event.setCancelled(true);
        player.sendActionBar(Text.bad("You can only look around in this world"));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onBreak(BlockBreakEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onPlace(BlockPlaceEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onIgnite(BlockIgniteEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onSign(SignChangeEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onBucketEmpty(PlayerBucketEmptyEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onBucketFill(PlayerBucketFillEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onHangingPlace(HangingPlaceEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onHangingBreak(HangingBreakByEntityEvent event) {
        stop(playerBehind(event.getRemover()), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onEntityPlace(EntityPlaceEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onArmorStand(PlayerArmorStandManipulateEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onEntityClick(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Player)) stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onVehicle(VehicleDamageEvent event) {
        stop(playerBehind(event.getAttacker()), event);
    }

    /** Fighting players and monsters is fine, pets and item frames are not. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player) && !(event.getEntity() instanceof Enemy)) stop(playerBehind(event.getDamager()), event);
    }

    @EventHandler(priority = EventPriority.LOW)
    void onUse(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null || !onlyLooking(event.getPlayer())) return;
        if (event.getAction() == Action.PHYSICAL) {
            if (block.getType() == Material.FARMLAND || block.getType() == Material.TURTLE_EGG) event.setCancelled(true);
        } else if (event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            if (!isHarmless(block.getType())) event.setUseInteractedBlock(Event.Result.DENY);
            // Hoes, axes, shovels and bone meal change the block they are used on. Eating doesn't.
            if (event.getItem() != null && !event.getItem().getType().isEdible()) event.setUseItemInHand(Event.Result.DENY);
        }
    }

    private static boolean isHarmless(Material type) {
        return Tag.DOORS.isTagged(type) || Tag.TRAPDOORS.isTagged(type) || Tag.FENCE_GATES.isTagged(type) || Tag.BUTTONS.isTagged(type)
            || type == Material.LEVER || type == Material.CRAFTING_TABLE || type == Material.ENDER_CHEST || type == Material.BELL;
    }

    private static @Nullable Player playerBehind(@Nullable Entity entity) {
        if (entity instanceof Player player) return player;
        return entity instanceof Projectile projectile && projectile.getShooter() instanceof Player player ? player : null;
    }
}
