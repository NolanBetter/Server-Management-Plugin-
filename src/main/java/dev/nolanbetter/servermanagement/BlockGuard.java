package dev.nolanbetter.servermanagement;

import io.papermc.paper.event.entity.SulfurCubeSwallowItemEvent;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.SulfurCube;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.minecart.CommandMinecart;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.bukkit.entity.minecart.SpawnerMinecart;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.TNTPrimeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.jspecify.annotations.Nullable;

/** TNT, command blocks, spawners and spawn eggs in the world. */
final class BlockGuard implements Listener {
    private final ServerManagement plugin;
    private final Rules rules;

    BlockGuard(ServerManagement plugin) {
        this.plugin = plugin;
        this.rules = plugin.rules();
    }

    /** Cancels and tells the player when they may not use the feature. */
    private boolean stop(Player player, Feature feature, Cancellable event, String what) {
        if (rules.allowed(player, feature)) return false;
        event.setCancelled(true);
        plugin.deny(player, feature, what);
        return true;
    }

    // ---- placing and breaking ----

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        Material type = event.getBlockPlaced().getType();
        if (type == Material.TNT) {
            stop(player, Feature.TNT, event, "tried to place TNT");
        } else if (isCommandBlock(type)) {
            stop(player, Feature.COMMAND_BLOCKS, event, "tried to place a command block");
        } else if ((type == Material.SPAWNER || type == Material.TRIAL_SPAWNER)
            && (player.getGameMode() == GameMode.CREATIVE || player.isOp())) {
            stop(player, Feature.MOBS, event, "tried to place a spawner");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onPlaced(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        UUID player = event.getPlayer().getUniqueId();
        if (block.getType() == Material.TNT) Trust.setTnt(block, player);
        else if (isCommandBlock(block.getType()) || isDispenser(block.getType())) Trust.set(block, player);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onBreak(BlockBreakEvent event) {
        if (isCommandBlock(event.getBlock().getType())) {
            stop(event.getPlayer(), Feature.COMMAND_BLOCKS, event, "tried to break a command block");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onBroken(BlockBreakEvent event) {
        if (event.getBlock().getType() == Material.TNT) Trust.forgetTnt(event.getBlock());
    }

    // ---- clicking blocks and using eggs ----

    @EventHandler(priority = EventPriority.LOW)
    void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (event.getAction().isRightClick() && isEgg(event.getMaterial()) && !rules.allowed(player, Feature.EGGS)) {
            event.setCancelled(true);
            plugin.deny(player, Feature.EGGS, "tried to use a spawn egg");
            return;
        }
        Block block = event.getClickedBlock();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || block == null || event.useInteractedBlock() == Event.Result.DENY) return;
        if (isCommandBlock(block.getType())) {
            if (stop(player, Feature.COMMAND_BLOCKS, event, "tried to open a command block")) return;
            boolean wasBlocked = !rules.allowed(Trust.of(block), Feature.COMMAND_BLOCKS, null);
            if (Trust.set(block, player.getUniqueId()) && wasBlocked) {
                player.sendMessage(Text.info("This command block is now yours, so it can run again."));
            }
        } else if (isDispenser(block.getType())) {
            Trust.set(block, player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        if (isEgg(player.getInventory().getItem(event.getHand()).getType())
            && stop(player, Feature.EGGS, event, "tried to use a spawn egg")) return;
        if (event.getRightClicked() instanceof CommandMinecart cart
            && !stop(player, Feature.COMMAND_BLOCKS, event, "tried to open a command block minecart")) {
            Trust.set(cart, player.getUniqueId());
        }
    }

    // ---- lighting TNT ----

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onPrime(TNTPrimeEvent event) {
        Player player = playerBehind(event.getPrimingEntity());
        if (player != null) {
            stop(player, Feature.TNT, event, "tried to light TNT");
            return;
        }
        // One TNT setting off the next is fine: the first one was already checked.
        if (event.getPrimingEntity() instanceof TNTPrimed || event.getPrimingEntity() instanceof ExplosiveMinecart) return;
        // Redstone, fire or a dispenser: go by who placed the TNT.
        if (!rules.allowed(Trust.ofTnt(event.getBlock()), Feature.TNT, event.getBlock().getWorld())) {
            event.setCancelled(true);
            plugin.denyMachine(Feature.TNT, "tnt:" + event.getBlock().getLocation(), "TNT that nobody is allowed to use was about to go off at " + where(event.getBlock().getLocation()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onPrimed(TNTPrimeEvent event) {
        Trust.forgetTnt(event.getBlock());
    }

    /** TNT minecarts, and sulfur cubes that swallowed a TNT block. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onExplode(ExplosionPrimeEvent event) {
        Entity entity = event.getEntity();
        if (!(entity instanceof ExplosiveMinecart) && !(entity instanceof SulfurCube)) return;
        if (rules.allowed(Trust.of(entity), Feature.TNT, entity.getWorld())) return;
        event.setCancelled(true);
        plugin.denyMachine(Feature.TNT, "boom:" + entity.getUniqueId(), "A " + entity.getType().getKey().getKey().replace('_', ' ')
            + " with TNT was about to explode at " + where(entity.getLocation()));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onCubeSwallow(SulfurCubeSwallowItemEvent event) {
        if (event.getNewItem().getType() != Material.TNT) return;
        if (!stop(event.getPlayer(), Feature.TNT, event, "tried to feed TNT to a sulfur cube")) {
            Trust.set(event.getEntity(), event.getPlayer().getUniqueId());
        }
    }

    // ---- minecarts ----

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onPlaceEntity(EntityPlaceEvent event) {
        Feature feature = switch (event.getEntity()) {
            case ExplosiveMinecart cart -> Feature.TNT;
            case CommandMinecart cart -> Feature.COMMAND_BLOCKS;
            case SpawnerMinecart cart -> Feature.MOBS;
            default -> null;
        };
        Player player = event.getPlayer();
        if (feature == null || player == null) return;
        if (!stop(player, feature, event, "tried to place a " + event.getEntity().getType().getKey().getKey().replace('_', ' '))) {
            Trust.set(event.getEntity(), player.getUniqueId());
        }
    }

    // ---- dispensers ----

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onDispense(BlockDispenseEvent event) {
        Material item = event.getItem().getType();
        Set<Feature> features = dispensed(event.getItem());
        if (features.isEmpty() || event.getBlock().getType() == Material.DROPPER) return;
        UUID user = Trust.of(event.getBlock());
        Feature feature = features.stream().filter(needed -> !rules.allowed(user, needed, event.getBlock().getWorld())).findFirst().orElse(null);
        if (feature != null) {
            event.setCancelled(true);
            plugin.denyMachine(feature, "dispenser:" + event.getBlock().getLocation(), "A dispenser at " + where(event.getBlock().getLocation())
                + " tried to use " + item.getKey().getKey().replace('_', ' '));
        } else if (item == Material.TNT_MINECART && user != null) {
            // The minecart appears during this tick, so mark it as this player's afterwards.
            Location near = event.getBlock().getLocation().toCenterLocation();
            Bukkit.getScheduler().runTask(plugin, () -> {
                for (ExplosiveMinecart cart : near.getNearbyEntitiesByType(ExplosiveMinecart.class, 2)) {
                    if (Trust.of(cart) == null) Trust.set(cart, user);
                }
            });
        }
    }

    /** The rules a dispenser falls under when it uses this item. */
    private static Set<Feature> dispensed(ItemStack item) {
        Set<Feature> features = EnumSet.noneOf(Feature.class);
        Material type = item.getType();
        // Since 26.3 an item can carry what a dispenser does with it, so dirt can turn into TNT.
        String data = ItemCleaner.isChanged(item, "dispense_behavior") ? item.getItemMeta().getAsComponentString() : "";
        if (!data.isEmpty()) features.add(Feature.OP_ITEMS);
        if (type == Material.TNT || type == Material.TNT_MINECART || data.contains("tnt")) features.add(Feature.TNT);
        if (isCommandBlock(type) || type == Material.COMMAND_BLOCK_MINECART) features.add(Feature.COMMAND_BLOCKS);
        if (type == Material.SPAWNER || type == Material.TRIAL_SPAWNER) features.add(Feature.MOBS);
        if (isEgg(type) || data.contains("spawn_egg") || data.contains("spawn_mob")) features.add(Feature.EGGS);
        return features;
    }

    // ---- pistons carry TNT along with its owner ----

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onExtend(BlockPistonExtendEvent event) {
        moveTnt(event.getBlocks(), event.getDirection());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onRetract(BlockPistonRetractEvent event) {
        moveTnt(event.getBlocks(), event.getDirection());
    }

    private static void moveTnt(List<Block> blocks, BlockFace direction) {
        record Moved(Block to, UUID owner) {}
        List<Moved> moved = new java.util.ArrayList<>();
        for (Block block : blocks) {
            if (block.getType() != Material.TNT) continue;
            UUID owner = Trust.ofTnt(block);
            if (owner == null) continue;
            Trust.forgetTnt(block);
            moved.add(new Moved(block.getRelative(direction), owner));
        }
        for (Moved move : moved) Trust.setTnt(move.to(), move.owner());
    }

    // ---- helpers ----

    private static @Nullable Player playerBehind(@Nullable Entity entity) {
        if (entity instanceof Player player) return player;
        return entity instanceof Projectile projectile && projectile.getShooter() instanceof Player player ? player : null;
    }

    static boolean isCommandBlock(Material type) {
        return switch (type) {
            case COMMAND_BLOCK, CHAIN_COMMAND_BLOCK, REPEATING_COMMAND_BLOCK, STRUCTURE_BLOCK, JIGSAW -> true;
            default -> false;
        };
    }

    private static boolean isDispenser(Material type) {
        return type == Material.DISPENSER;
    }

    static boolean isEgg(Material type) {
        return type.getKey().getKey().endsWith("_spawn_egg");
    }

    private static String where(Location at) {
        return at.getWorld().getName() + " " + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ();
    }
}
