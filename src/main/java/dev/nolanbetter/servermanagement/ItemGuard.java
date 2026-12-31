package dev.nolanbetter.servermanagement;

import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/** Keeps spawn eggs, hacked items and signs with commands out of the inventories of players who may not have them. */
final class ItemGuard implements Listener {
    private final ServerManagement plugin;
    private final Rules rules;
    private final Set<UUID> waiting = new HashSet<>();

    ItemGuard(ServerManagement plugin) {
        this.plugin = plugin;
        this.rules = plugin.rules();
    }

    void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::checkEveryone, 100, 100);
    }

    void checkEveryone() {
        for (Player player : Bukkit.getOnlinePlayers()) check(player);
    }

    @EventHandler
    void onJoin(PlayerJoinEvent event) {
        checkSoon(event.getPlayer());
    }

    /** Spawn eggs from a friend's own world don't come along to the main worlds. */
    @EventHandler
    void onChangeWorld(PlayerChangedWorldEvent event) {
        checkSoon(event.getPlayer());
    }

    /** Fires for every way an item can arrive: /give, picking up, chests, creative. */
    @EventHandler(priority = EventPriority.MONITOR)
    void onSlotChange(PlayerInventorySlotChangeEvent event) {
        if (!event.getNewItemStack().isEmpty()) checkSoon(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onCreative(InventoryCreativeEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || exempt(player)) return;
        ItemCleaner.Result result = clean(player, event.getCursor());
        if (result.feature() == null) return;
        plugin.deny(player, result.feature(), "tried to take " + describe(event.getCursor()) + " from creative");
        event.setCursor(result.item() == null ? ItemStack.empty() : result.item());
    }

    private void checkSoon(Player player) {
        if (exempt(player) || !waiting.add(player.getUniqueId())) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            waiting.remove(player.getUniqueId());
            check(player);
        });
    }

    private void check(Player player) {
        if (!player.isOnline() || exempt(player)) return;
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null) continue;
            ItemCleaner.Result result = clean(player, item);
            if (result.feature() == null) continue;
            inventory.setItem(slot, result.item());
            plugin.deny(player, result.feature(), "had " + describe(item));
        }
        ItemStack cursor = player.getItemOnCursor();
        ItemCleaner.Result result = clean(player, cursor);
        if (result.feature() != null) {
            player.setItemOnCursor(result.item());
            plugin.deny(player, result.feature(), "had " + describe(cursor));
        }
    }

    private ItemCleaner.Result clean(Player player, ItemStack item) {
        return ItemCleaner.clean(item, feature -> rules.allowed(player, feature), "delete".equalsIgnoreCase(plugin.getConfig().getString("bad-items")));
    }

    private boolean exempt(Player player) {
        return rules.allowed(player, Feature.EGGS) && rules.allowed(player, Feature.ATTRIBUTES) && rules.allowed(player, Feature.OP_ITEMS)
            && rules.allowed(player, Feature.COMMAND_BLOCKS);
    }

    private static String describe(ItemStack item) {
        String name = item.getType().getKey().getKey().replace('_', ' ');
        return BlockGuard.isEgg(item.getType()) ? "a " + name : "a hacked " + name;
    }
}
