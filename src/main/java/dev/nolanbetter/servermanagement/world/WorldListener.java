package dev.nolanbetter.servermanagement.world;

import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.Text;
import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/** Who gets into friends' worlds, and the game mode they have there. */
final class WorldListener implements Listener {
    /** The game mode somebody had in the main worlds, to give back when they return. */
    private static final NamespacedKey OLD_MODE = new NamespacedKey("servermanagement", "game_mode_before");
    /** Whether somebody is outside the main worlds. */
    private static final NamespacedKey AWAY = new NamespacedKey("servermanagement", "away");

    private final ServerManagement plugin;
    private final WorldService worlds;

    WorldListener(ServerManagement plugin, WorldService worlds) {
        this.plugin = plugin;
        this.worlds = worlds;
    }

    /** Also catches /tp and /mv tp, so a closed world is really closed. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    void onTeleport(PlayerTeleportEvent event) {
        if (event.getTo().getWorld().equals(event.getFrom().getWorld())) return;
        WorldInfo to = worlds.of(event.getTo().getWorld());
        if (to == worlds.of(event.getFrom().getWorld()) || worlds.mayJoin(event.getPlayer(), to)) return;
        event.setCancelled(true);
        event.getPlayer().sendActionBar(Text.bad(to.title + " isn't open for you"));
    }

    /**
     * Whoever left in another world starts at the main spawn again. If that world is asleep, the server would put
     * them at the same coordinates in the overworld, which can be high in the air or inside a mountain.
     */
    @EventHandler(priority = EventPriority.HIGH)
    void onSpawn(AsyncPlayerSpawnLocationEvent event) {
        UUID player = event.getConnection().getProfile().getId();
        boolean wasAway = player != null && Bukkit.getOfflinePlayer(player).getPersistentDataContainer().has(AWAY);
        if (wasAway || !WorldService.isMain(event.getSpawnLocation().getWorld())) {
            event.setSpawnLocation(WorldService.mainWorld().getSpawnLocation().toCenterLocation());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    void onJoin(PlayerJoinEvent event) {
        rememberIfAway(event.getPlayer());
        fixGameMode(event.getPlayer());
    }

    /** A little later, so this has the last word after Multiverse. */
    @EventHandler(priority = EventPriority.MONITOR)
    void onChangeWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        PersistentDataContainer data = player.getPersistentDataContainer();
        if (!worlds.of(event.getFrom()).isFriendWorld() && worlds.of(player.getWorld()).isFriendWorld()) {
            data.set(OLD_MODE, PersistentDataType.STRING, player.getGameMode().name());
        }
        rememberIfAway(player);
        player.updateCommands();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) fixGameMode(player);
        }, 2);
    }

    private static void rememberIfAway(Player player) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        if (WorldService.isMain(player.getWorld())) data.remove(AWAY);
        else data.set(AWAY, PersistentDataType.BOOLEAN, true);
    }

    private void fixGameMode(Player player) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        WorldInfo here = worlds.of(player.getWorld());
        if (here.isFriendWorld()) {
            player.setGameMode(here.gameMode);
            return;
        }
        String before = data.get(OLD_MODE, PersistentDataType.STRING);
        if (before == null) return;
        data.remove(OLD_MODE);
        player.setGameMode(GameMode.valueOf(before));
    }
}
