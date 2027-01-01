package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.bedrock.BedrockMenu;
import io.papermc.paper.event.player.PlayerClientLoadedWorldEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.jspecify.annotations.Nullable;

/** Opens and closes menus, and turns what the player presses into clicks and scrolling. */
public final class MenuManager implements Listener {
    private static final int WORLDS_TAB = 1;

    private final ServerManagement plugin;
    private final Map<UUID, MenuSession> sessions = new HashMap<>();
    private final Menu management, home;
    private final ChestMenu chests;
    /** Players whose game is still loading after they joined. */
    private final Set<UUID> joining = new HashSet<>();

    public MenuManager(ServerManagement plugin) {
        this.plugin = plugin;
        chests = new ChestMenu(plugin);
        Bukkit.getPluginManager().registerEvents(chests, plugin);
        management = new Menu(player -> plugin.rules().isOwner(player.getUniqueId()), player -> "Owner", List.of(
            new Menu.Tab("Rules", RulesPage::new),
            new Menu.Tab("Players", PlayersPage::new),
            new Menu.Tab("Worlds", () -> new WorldsPage(WorldsPage.Show.MANAGE)),
            new Menu.Tab("Lag", LagPage::new),
            new Menu.Tab("Activity", ActivityPage::new),
            new Menu.Tab("Settings", () -> new SettingsPage(true))));
        home = new Menu(player -> true, player -> "In " + plugin.worlds().of(player.getWorld()).title, List.of(
            new Menu.Tab("Home", HomePage::new),
            new Menu.Tab("Worlds", () -> new WorldsPage(WorldsPage.Show.ALL)),
            new Menu.Tab("My Worlds", () -> new WorldsPage(WorldsPage.Show.MINE)),
            new Menu.Tab("Settings", () -> new SettingsPage(false))));
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (MenuSession session : List.copyOf(sessions.values())) {
                if (!session.isClosed()) session.tick();
            }
        }, 1, 1);
    }

    /** The /admin menu. Only for owners. */
    public void openManagement(Player player) {
        if (!plugin.rules().isOwner(player.getUniqueId())) return;
        if (OldGame.isPlaying(player)) player.sendMessage(Component.text("Your version of Minecraft is too old to show this menu. Use /sm help instead.", NamedTextColor.RED));
        else open(player, management, 0);
    }

    /** The /menu home page, for everybody. */
    public void openHome(Player player) {
        if (OldGame.isPlaying(player)) chests.open(player);
        else open(player, home, 0);
    }

    /** The worlds tab of that same menu. */
    public void openWorlds(Player player) {
        if (OldGame.isPlaying(player)) chests.open(player);
        else open(player, home, WORLDS_TAB);
    }

    public boolean isOpen(Player player) {
        return sessions.containsKey(player.getUniqueId());
    }

    private void open(Player player, Menu menu, int tab) {
        if (sessions.containsKey(player.getUniqueId())) {
            close(player);
            return;
        }
        if (player.isDead()) return;
        if (player.isSleeping()) player.wakeup(false);
        if (player.isInsideVehicle()) player.leaveVehicle();
        player.closeInventory();
        MenuSession session = new MenuSession(plugin, player, menu);
        if (!session.isSeated()) {
            session.close(true);
            player.sendMessage(Component.text("Another plugin stopped the menu from opening here. You can still use /sm help.", NamedTextColor.RED));
            return;
        }
        if (tab != 0) session.openTab(tab);
        sessions.put(player.getUniqueId(), session);
    }

    // ---- opening it for everybody who joins ----

    @EventHandler
    void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!plugin.getConfig().getBoolean("menu.open-on-join", true) || !ClientView.isRealPlayer(player)) return;
        joining.add(player.getUniqueId());
        // In case their game never says it is done loading.
        Bukkit.getScheduler().runTaskLater(plugin, () -> welcome(player), 200);
    }

    @EventHandler
    void onLoaded(PlayerClientLoadedWorldEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> welcome(event.getPlayer()), 5);
    }

    private void welcome(Player player) {
        if (!player.isOnline() || player.isDead() || !joining.remove(player.getUniqueId()) || isOpen(player)) return;
        if (plugin.isBedrock(player)) new BedrockMenu(plugin, plugin.bedrock()).home(player);
        else openHome(player);
    }

    public void close(Player player) {
        end(player, true);
    }

    public void closeAll() {
        for (MenuSession session : List.copyOf(sessions.values())) session.close(true);
        sessions.clear();
    }

    private void end(Player player, boolean goBack) {
        MenuSession session = sessions.remove(player.getUniqueId());
        if (session != null) session.close(goBack);
    }

    private @Nullable MenuSession of(Entity entity) {
        return sessions.get(entity.getUniqueId());
    }

    /** Runs after the current event, because closing inside some events confuses the server. */
    private void closeSoon(Player player) {
        Bukkit.getScheduler().runTask(plugin, () -> close(player));
    }

    // ---- clicking ----

    @EventHandler(priority = EventPriority.LOWEST)
    void onSwing(PlayerAnimationEvent event) {
        MenuSession session = of(event.getPlayer());
        if (session == null) return;
        event.setCancelled(true);
        session.click();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onRightClick(PlayerInteractAtEntityEvent event) {
        MenuSession session = of(event.getPlayer());
        if (session == null) return;
        event.setCancelled(true);
        session.click();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onAttack(PrePlayerAttackEntityEvent event) {
        ignore(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onInteractEntity(PlayerInteractEntityEvent event) {
        ignore(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onInteract(PlayerInteractEvent event) {
        ignore(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onBreak(BlockBreakEvent event) {
        ignore(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onBlockDamage(BlockDamageEvent event) {
        ignore(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onDrop(PlayerDropItemEvent event) {
        ignore(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onSwap(PlayerSwapHandItemsEvent event) {
        ignore(event.getPlayer(), event);
    }

    /** Nothing in the world should react while the menu is open. */
    private void ignore(Player player, Cancellable event) {
        if (of(player) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onScroll(PlayerItemHeldEvent event) {
        MenuSession session = of(event.getPlayer());
        if (session == null) return;
        event.setCancelled(true);
        int moved = Math.floorMod(event.getNewSlot() - event.getPreviousSlot(), 9);
        if (moved != 0) session.scroll(moved <= 4 ? moved : moved - 9);
    }

    // ---- closing ----

    /** Pressing E asks for the horse's inventory. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onInventory(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player) || of(player) == null) return;
        event.setCancelled(true);
        closeSoon(player);
    }

    /** Sneaking gets off the horse. */
    @EventHandler
    void onDismount(EntityDismountEvent event) {
        if (event.getEntity() instanceof Player player) {
            MenuSession session = of(player);
            if (session != null && session.owns(event.getDismounted())) closeSoon(player);
        }
    }

    /** The menu can't get you killed: any damage closes it. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && of(player) != null) closeSoon(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onTeleport(PlayerTeleportEvent event) {
        if (event.getCause() == PlayerTeleportEvent.TeleportCause.DISMOUNT) return; // getting off the horse, see above
        MenuSession session = of(event.getPlayer());
        if (session != null && !session.isClosed()) end(event.getPlayer(), false);
    }

    @EventHandler
    void onDeath(PlayerDeathEvent event) {
        end(event.getPlayer(), false);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onQuit(PlayerQuitEvent event) {
        joining.remove(event.getPlayer().getUniqueId());
        end(event.getPlayer(), false);
    }
}
