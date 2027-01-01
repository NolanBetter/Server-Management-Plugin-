package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.PlayerService.Person;
import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.Text;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import dev.nolanbetter.servermanagement.world.WorldService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/** The /menu for old versions of the game: a chest with a block for every world. */
public final class ChestMenu implements Listener {
    private static final int SIZE = 54, FIRST_WORLD = 9, WORLDS = 36;
    private static final int NEWS = 2, YOU = 4, ONLINE = 6, BEFORE = 45, CLOSE = 49, AFTER = 53;

    private final ServerManagement plugin;

    public ChestMenu(ServerManagement plugin) {
        this.plugin = plugin;
    }

    /** Marks the chest as ours, and knows what every slot does. */
    private static final class Window implements InventoryHolder {
        final Map<Integer, Runnable> actions = new HashMap<>();
        final Inventory chest = Bukkit.createInventory(this, SIZE, Component.text("Worlds"));

        @Override
        public Inventory getInventory() {
            return chest;
        }
    }

    void open(Player player) {
        open(player, 0);
    }

    private void open(Player player, int page) {
        WorldService worlds = plugin.worlds();
        Window window = new Window();
        List<String> news = plugin.news().isBlank() ? List.of("There is no news.") : List.of(plugin.news().split("\n"));
        put(window, NEWS, Material.PAPER, "News", news, null);
        put(window, YOU, Material.BOOK, player.getName(), List.of(
            "Played: " + player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20 / 3600 + " hours",
            "Deaths: " + player.getStatistic(Statistic.DEATHS),
            "Player kills: " + player.getStatistic(Statistic.PLAYER_KILLS)), null);
        List<String> online = new ArrayList<>();
        for (Person person : plugin.players().online()) {
            Player other = Bukkit.getPlayer(person.id());
            if (other != null) online.add(person.name() + " - " + worlds.of(other.getWorld()).title);
        }
        put(window, ONLINE, Material.PLAYER_HEAD, "Online (" + online.size() + ")", online.subList(0, Math.min(online.size(), 20)), null);

        List<WorldInfo> all = worlds.list(player);
        int first = page * WORLDS;
        for (int i = first; i < Math.min(all.size(), first + WORLDS); i++) putWorld(window, FIRST_WORLD + i - first, player, all.get(i));
        if (page > 0) put(window, BEFORE, Material.ARROW, "Page before", List.of(), () -> open(player, page - 1));
        if (all.size() > first + WORLDS) put(window, AFTER, Material.ARROW, "Next page", List.of(), () -> open(player, page + 1));
        put(window, CLOSE, Material.BARRIER, "Close", List.of("Your version of Minecraft shows this small menu.", "Newer ones can also make worlds here."), player::closeInventory);
        player.openInventory(window.chest);
    }

    private void putWorld(Window window, int slot, Player player, WorldInfo info) {
        WorldService worlds = plugin.worlds();
        List<Player> here = worlds.playersIn(info);
        boolean open = worlds.mayJoin(player, info);
        List<String> lines = new ArrayList<>();
        if (info.isFriendWorld()) lines.add("Made by " + info.creator.name());
        lines.add(here.isEmpty() ? "Nobody is here" : here.size() + " here");
        lines.add(here.contains(player) ? "You are here. Click to go to its spawn." : open ? "Click to join" : "You can't join this one");
        put(window, slot, open ? icon(info) : Material.IRON_BARS, info.title, lines, open ? () -> {
            player.closeInventory();
            worlds.join(player, info, outcome -> player.sendMessage(outcome.ok() ? Text.good(outcome.message()) : Text.bad(outcome.message())));
        } : null);
    }

    private static Material icon(WorldInfo info) {
        return switch (info.environment) {
            case NETHER -> Material.NETHERRACK;
            case THE_END -> Material.END_STONE;
            default -> Material.GRASS_BLOCK;
        };
    }

    private static void put(Window window, int slot, Material material, String title, List<String> lines, @org.jspecify.annotations.Nullable Runnable action) {
        ItemStack item = ItemStack.of(material);
        item.editMeta(meta -> {
            meta.displayName(Component.text(title, NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
            meta.lore(lines.stream().map(line -> (Component) Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)).toList());
        });
        window.chest.setItem(slot, item);
        if (action != null) window.actions.put(slot, action);
    }

    /** Nothing can be taken out or put in, also not with the number keys or by shift clicking. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder(false) instanceof Window window)) return;
        event.setCancelled(true);
        Runnable action = event.getRawSlot() < SIZE ? window.actions.get(event.getRawSlot()) : null;
        // Opening another inventory inside this event confuses the server.
        if (action != null && event.getWhoClicked() instanceof Player) Bukkit.getScheduler().runTask(plugin, action);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder(false) instanceof Window) event.setCancelled(true);
    }
}
