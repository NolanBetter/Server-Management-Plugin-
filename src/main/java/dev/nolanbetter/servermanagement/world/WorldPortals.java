package dev.nolanbetter.servermanagement.world;

import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.jspecify.annotations.Nullable;

/** Portals in friends' worlds lead to that world's own Nether and End, or nowhere. Never to the main ones. */
final class WorldPortals implements Listener {
    private final ServerManagement plugin;
    private final WorldService worlds;

    WorldPortals(ServerManagement plugin, WorldService worlds) {
        this.plugin = plugin;
        this.worlds = worlds;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    void onPlayer(PlayerPortalEvent event) {
        World from = event.getFrom().getWorld();
        WorldInfo info = worlds.of(from);
        if (!info.isFriendWorld()) return;
        Player player = event.getPlayer();
        if (event.getCause() == TeleportCause.END_GATEWAY) return; // stays inside the same End
        event.setCancelled(true); // stays closed if anything goes wrong, so nobody ends up in the main Nether
        if (event.getCause() == TeleportCause.NETHER_PORTAL) {
            Location to = netherSide(info, event.getFrom());
            if (to == null) {
                refuse(player);
                return;
            }
            event.setCancelled(false);
            event.setTo(to);
            event.setCanCreatePortal(true);
            event.setSearchRadius(to.getWorld().getEnvironment() == Environment.NETHER ? 16 : 128);
        } else if (event.getCause() == TeleportCause.END_PORTAL) {
            // Done by hand, because Minecraft only builds the obsidian platform in the main End.
            Location to = endSide(info, from);
            if (to == null) refuse(player);
            else Bukkit.getScheduler().runTask(plugin, () -> player.teleportAsync(to, TeleportCause.PLUGIN));
        }
    }

    /** Items, mobs and minecarts. */
    @EventHandler(priority = EventPriority.HIGHEST)
    void onEntity(EntityPortalEvent event) {
        WorldInfo info = worlds.of(event.getFrom().getWorld());
        if (!info.isFriendWorld()) return;
        boolean nether = event.getTo() != null && (event.getTo().getWorld().getEnvironment() == Environment.NETHER
            || event.getFrom().getWorld().getEnvironment() == Environment.NETHER);
        Location to = nether ? netherSide(info, event.getFrom()) : null;
        if (to == null) event.setCancelled(true);
        else event.setTo(to);
    }

    private static void refuse(Player player) {
        player.sendActionBar(Text.bad("Portals are off in this world"));
    }

    private @Nullable Location netherSide(WorldInfo info, Location from) {
        World world = from.getWorld();
        if (world.getName().equals(info.name) ? !info.portals || world.getEnvironment() != Environment.NORMAL
            : world.getEnvironment() != Environment.NETHER) return null;
        boolean goingDown = world.getEnvironment() == Environment.NORMAL;
        World to = goingDown ? worlds.linkedWorld(info, Environment.NETHER) : openMain(info);
        if (to == null) return null;
        double scale = goingDown ? 1 / 8.0 : 8;
        double y = Math.clamp(from.getY(), to.getMinHeight() + 8, to.getMinHeight() + to.getLogicalHeight() - 16);
        return new Location(to, from.getX() * scale, y, from.getZ() * scale, from.getYaw(), from.getPitch());
    }

    private @Nullable Location endSide(WorldInfo info, World from) {
        if (from.getEnvironment() == Environment.THE_END) {
            // Leaving: from a world that is an End itself, or back up from the End below a friend's world.
            World to = from.getName().equals(info.name) ? from : openMain(info);
            return to == null ? null : SafeSpot.near(WorldService.spawn(to));
        }
        if (!info.portals || !from.getName().equals(info.name)) return null;
        World end = worlds.linkedWorld(info, Environment.THE_END);
        return end == null ? null : SafeSpot.endPlatform(end);
    }

    private @Nullable World openMain(WorldInfo info) {
        try {
            return worlds.open(info);
        } catch (WorldFiles.Failed e) {
            plugin.getLogger().warning("Could not open " + info.name + ": " + e.getMessage());
            return null;
        }
    }
}
