package dev.nolanbetter.servermanagement.world;

import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.menu.ClientView;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.jspecify.annotations.Nullable;

/** What players see of other worlds: chat that stays inside one, and which world everyone is in on the Tab list. */
public final class WorldPresence implements Listener {
    private final ServerManagement plugin;
    private final WorldService worlds;

    public WorldPresence(ServerManagement plugin) {
        this.plugin = plugin;
        this.worlds = plugin.worlds();
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::refreshTab, 20, 100);
    }

    // ---- chat ----

    private boolean canHear(World speaker, World listener) {
        WorldInfo from = worlds.of(speaker), to = worlds.of(listener);
        return from == to || !from.ownChat && !to.ownChat;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onChat(AsyncChatEvent event) {
        World from = event.getPlayer().getWorld();
        event.viewers().removeIf(viewer -> viewer instanceof Player player && !canHear(from, player.getWorld()));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    void onDeath(PlayerDeathEvent event) {
        if (tellNearby(event.getPlayer(), event.deathMessage())) event.deathMessage(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    void onAdvancement(PlayerAdvancementDoneEvent event) {
        if (tellNearby(event.getPlayer(), event.message())) event.message(null);
    }

    /** Sends the message only to those who may hear it. Returns false if that is everybody, so the game can do it. */
    private boolean tellNearby(Player about, @Nullable Component message) {
        World from = about.getWorld();
        if (message == null || Bukkit.getOnlinePlayers().stream().allMatch(player -> canHear(from, player.getWorld()))) return false;
        Bukkit.getConsoleSender().sendMessage(message);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (canHear(from, player.getWorld())) player.sendMessage(message);
        }
        return true;
    }

    // ---- the Tab list ----

    @EventHandler(priority = EventPriority.MONITOR)
    void onJoin(PlayerJoinEvent event) {
        refreshTab();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onChangeWorld(PlayerChangedWorldEvent event) {
        refreshTab();
    }

    public void refreshTab() {
        boolean showWorld = plugin.getConfig().getBoolean("tab.show-world", true), hideBots = plugin.getConfig().getBoolean("tab.hide-bots", true);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!ClientView.isRealPlayer(player)) {
                for (Player viewer : Bukkit.getOnlinePlayers()) {
                    if (hideBots) viewer.unlistPlayer(player);
                    else if (!viewer.isListed(player)) viewer.listPlayer(player);
                }
            } else if (showWorld) {
                Component name = Component.text(player.getName() + "  ", NamedTextColor.WHITE)
                    .append(Component.text(worlds.of(player.getWorld()).title, NamedTextColor.GRAY));
                if (!name.equals(player.playerListName())) player.playerListName(name);
            }
        }
    }
}
