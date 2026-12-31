package dev.nolanbetter.servermanagement.world;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.Text;
import dev.nolanbetter.servermanagement.menu.ClientView;
import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent;
import io.papermc.paper.event.world.WorldGameRuleChangeEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

/** Where players start, who gets into which world, and what changes when they go from one to another. */
final class WorldListener implements Listener {
    private final ServerManagement plugin;
    private final WorldService worlds;
    /** Where players came from, between the teleport and arriving in the other world. */
    private final Map<UUID, Location> leaving = new HashMap<>();

    WorldListener(ServerManagement plugin, WorldService worlds) {
        this.plugin = plugin;
        this.worlds = worlds;
    }

    // ---- coming and going ----

    /** Everybody starts at the spawn of the main overworld. Bots don't come through here, so they stay where they were. */
    @EventHandler(priority = EventPriority.HIGH)
    void onSpawn(AsyncPlayerSpawnLocationEvent event) {
        event.setSpawnLocation(WorldService.spawn(WorldService.mainWorld()));
    }

    @EventHandler(priority = EventPriority.LOW)
    void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!ClientView.isRealPlayer(player)) {
            worlds.botArrived(player.getWorld());
            return;
        }
        worlds.states().settle(player, null);
        if (!player.isDead()) player.setGameMode(GameMode.SURVIVAL);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onQuit(PlayerQuitEvent event) {
        worlds.states().rememberNow(event.getPlayer());
        worlds.states().forget(event.getPlayer());
        leaving.remove(event.getPlayer().getUniqueId());
    }

    /** First of all listeners, so the others already see the items and game mode that belong to the new world. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onChangeWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        if (!ClientView.isRealPlayer(player)) {
            worlds.botArrived(player.getWorld());
            return;
        }
        Location left = leaving.remove(player.getUniqueId());
        worlds.states().settle(player, left != null && left.getWorld().equals(event.getFrom()) ? left : null);
    }

    // ---- dying ----

    /** In a friend's world people come back at their bed there or at its spawn, never in another world. */
    @EventHandler(priority = EventPriority.HIGH)
    void onRespawn(PlayerRespawnEvent event) {
        World died = event.getPlayer().getWorld();
        if (worlds.states().sameServer(died, event.getRespawnLocation().getWorld())) {
            if (!worlds.of(died).isFriendWorld() || event.isBedSpawn() || event.isAnchorSpawn()) return;
        }
        WorldInfo info = worlds.of(died);
        World home = info.isFriendWorld() ? worlds.openDimension(info, info.name) : null;
        event.setRespawnLocation(SafeSpot.near(WorldService.spawn(home != null ? home : WorldService.mainWorld())));
    }

    /** For players who were dead when they joined, and were left alone until now. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onRespawned(PlayerPostRespawnEvent event) {
        worlds.states().settle(event.getPlayer(), null);
    }

    // ---- teleporting ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        World from = event.getFrom().getWorld(), to = event.getTo().getWorld();
        if (from.equals(to) || worlds.states().sameServer(from, to)) return;
        WorldInfo target = worlds.of(to);
        boolean owner = plugin.rules().isOwner(player.getUniqueId());
        boolean command = event.getCause() == TeleportCause.COMMAND;
        if (owner || command && plugin.isTrustedTeleport()) return; // whoever the owner brings along may come
        String problem = command || event.getCause() == TeleportCause.SPECTATE ? "You can only teleport to players in the same world" : null;
        if (problem == null && ClientView.isRealPlayer(player) && !worlds.mayJoin(player, target)) problem = target.title + " isn't open for you";
        if (problem == null) return;
        event.setCancelled(true);
        player.sendActionBar(Text.bad(problem));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onTeleported(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        World from = event.getFrom().getWorld(), to = event.getTo().getWorld();
        if (from.equals(to)) return;
        leaving.put(player.getUniqueId(), event.getFrom().clone());
        // When the owner teleports to somebody in another world, it is to have a look as a spectator.
        if (event.getCause() == TeleportCause.COMMAND && plugin.rules().isOwner(player.getUniqueId())
            && !worlds.states().sameServer(from, to)) worlds.states().visitNext(player);
    }

    // ---- game rules ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    void onGameRule(WorldGameRuleChangeEvent event) {
        if (!worlds.of(event.getWorld()).isFriendWorld()) return;
        String limited = GameRuleList.limited(event.getGameRule(), event.getValue());
        if (!limited.equals(event.getValue())) {
            event.setValue(limited);
            if (event.getCommandSender() != null) event.getCommandSender().sendMessage(Text.info("The highest that can go is " + limited + ", because all worlds share one server."));
        }
        worlds.ruleChanged(event.getWorld(), event.getGameRule(), limited);
    }
}
