package dev.nolanbetter.servermanagement.world;

import dev.nolanbetter.servermanagement.CommandScanner;
import dev.nolanbetter.servermanagement.Feature;
import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.Text;
import dev.nolanbetter.servermanagement.menu.ClientView;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.PermissionAttachment;
import org.jspecify.annotations.Nullable;

/**
 * Makes everyone the boss of their own world and only of that one: which commands work where, that they
 * can't reach into other worlds, and switching game mode with F3 + F4 without being op.
 */
public final class Powers implements Listener {
    /** Commands that change a world or the players in it. In a friend's world only for its creator and ops, with cheats on. */
    private static final Set<String> CHEATS = Set.of("attribute", "clear", "clone", "compute", "damage", "data", "difficulty", "effect", "enchant",
        "execute", "experience", "fill", "fillbiome", "gamemode", "gamerule", "give", "item", "kill", "locate", "loot", "particle", "place",
        "playsound", "posteffect", "ride", "rotate", "seed", "setblock", "spawnpoint", "spreadplayers", "stopsound", "summon", "swing",
        "teleport", "tellraw", "time", "title", "tp", "weather", "xp");
    /** Settings of a whole world. In the main worlds they are the owner's. */
    private static final Set<String> WORLD_SETTINGS = Set.of("gamerule", "difficulty", "defaultgamemode", "worldborder", "setworldspawn");
    /** These have a better place in the menu, which also remembers them. */
    private static final Set<String> ONLY_IN_MENU = Set.of("defaultgamemode", "worldborder", "setworldspawn");
    private static final String GAME_MODE = "minecraft.command.gamemode";
    /** What the game itself asks for before it opens the F3 + F4 menu. */
    private static final byte MAY_SWITCH = 2, FULL_OP = 4, NOTHING = 0;

    private final ServerManagement plugin;
    private final WorldService worlds;
    private final CommandScanner scanner;
    private final Map<UUID, PermissionAttachment> given = new HashMap<>();

    public Powers(ServerManagement plugin, CommandScanner scanner) {
        this.plugin = plugin;
        this.worlds = plugin.worlds();
        this.scanner = scanner;
    }

    private boolean isOwner(Player player) {
        return plugin.rules().isOwner(player.getUniqueId());
    }

    // ---- handing out permissions ----

    /** Gives a player exactly the commands that count for them in the world they are in now. */
    public void refresh(Player player) {
        if (!ClientView.isRealPlayer(player)) return;
        WorldInfo here = worlds.of(player.getWorld());
        Set<String> wanted = new HashSet<>();
        if (worlds.maySwitchGameMode(player, here)) wanted.add(GAME_MODE);
        if (here.isFriendWorld() && worlds.mayCheat(player, here)) {
            wanted.add("minecraft.command.selector");
            for (String command : CHEATS) wanted.add("minecraft.command." + command);
        }
        PermissionAttachment attachment = given.computeIfAbsent(player.getUniqueId(), id -> player.addAttachment(plugin));
        if (!attachment.getPermissions().keySet().equals(wanted)) {
            for (String old : List.copyOf(attachment.getPermissions().keySet())) attachment.unsetPermission(old);
            for (String permission : wanted) attachment.setPermission(permission, true);
        }
        player.updateCommands();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onJoin(PlayerJoinEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onChangeWorld(org.bukkit.event.player.PlayerChangedWorldEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler
    void onQuit(PlayerQuitEvent event) {
        given.remove(event.getPlayer().getUniqueId());
    }

    // ---- F3 + F4 ----

    /**
     * The server sends the command list each time it also tells the game what op level the player has,
     * so this is the moment to correct that. It only changes what the game shows, not what is allowed.
     */
    @EventHandler(priority = EventPriority.HIGH)
    void onCommandList(PlayerCommandSendEvent event) {
        Player player = event.getPlayer();
        if (!ClientView.isRealPlayer(player)) return;
        if (!isOwner(player)) event.getCommands().removeIf(label -> whyNot(player, List.of(label), 1) != null);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            boolean maySwitch = worlds.maySwitchGameMode(player, worlds.of(player.getWorld()));
            player.sendOpLevel(!maySwitch ? NOTHING : player.isOp() ? FULL_OP : MAY_SWITCH);
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    void onSwitch(PlayerGameModeChangeEvent event) {
        if (event.getCause() != PlayerGameModeChangeEvent.Cause.GAMEMODE_SWITCHER) return;
        // Done by hand instead, so the owner doesn't get a chat message for every switch.
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (plugin.menu().isOpen(player)) return;
        WorldInfo here = worlds.of(player.getWorld());
        GameMode wanted = event.getNewGameMode();
        if (worlds.maySwitchGameMode(player, here)) player.setGameMode(wanted);
        else player.sendActionBar(Text.bad("You can't switch game mode in " + here.title));
    }

    // ---- commands ----

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    void onCommand(PlayerCommandPreprocessEvent event) {
        check(event);
    }

    /** Again at the end, in case another plugin swapped the command for a different one. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    void onChangedCommand(PlayerCommandPreprocessEvent event) {
        check(event);
    }

    private void check(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (isOwner(player)) return;
        String command = event.getMessage();
        List<String> labels = CommandScanner.labels(command);
        if (labels.stream().noneMatch(label -> is(label, CHEATS) || is(label, WORLD_SETTINGS))) return;
        String problem = whyNot(player, labels, command.strip().split("\\s+").length);
        if (problem == null) {
            String outside = CommandFence.findOutside(command, word -> elsewhere(player.getWorld(), word));
            if (outside != null) problem = outside + " is in another world";
        }
        if (problem != null) {
            event.setCancelled(true);
            player.sendMessage(Text.bad(problem + "."));
            return;
        }
        event.setMessage(CommandFence.limitSelectors(command));
        if (labels.stream().anyMatch(label -> is(label, Set.of("difficulty")))) {
            World world = player.getWorld();
            Bukkit.getScheduler().runTask(plugin, () -> worlds.readDifficulty(world));
        }
    }

    /** What stops this player from using these commands in the world they are in, or null. */
    private @Nullable String whyNot(Player player, List<String> labels, int words) {
        WorldInfo here = worlds.of(player.getWorld());
        for (String label : labels) {
            boolean setting = is(label, WORLD_SETTINGS);
            if (!setting && !is(label, CHEATS)) continue;
            boolean ownGameMode = is(label, Set.of("gamemode")) && words < 3 && labels.size() == 1;
            if (!here.isFriendWorld()) {
                if (setting && !plugin.rules().allowed(player.getUniqueId(), Feature.SERVER, null)) {
                    return "Only " + plugin.rules().ownerLabel() + " can change that in the main worlds. In your own world you can";
                }
                if (is(label, Set.of("gamemode")) && !ownGameMode && !player.isOp()) return "You can only change your own game mode";
                continue;
            }
            if (ownGameMode && worlds.maySwitchGameMode(player, here)) continue;
            if (!worlds.mayCheat(player, here)) {
                return worlds.role(player.getUniqueId(), here) == Role.OP
                    ? "Cheats are off in " + here.title + ". Turn them on in its settings in /menu" : "Only the creator and ops of " + here.title + " can use that here";
            }
            if (is(label, ONLY_IN_MENU)) return "Change that in the settings of " + here.title + " in /menu";
        }
        return null;
    }

    private boolean is(String label, Set<String> commands) {
        return scanner.names(label).stream().anyMatch(commands::contains);
    }

    /** The name of the player, mob or world this word stands for, if that isn't in the same world as the command. */
    private @Nullable String elsewhere(World world, String word) {
        Entity entity = Bukkit.getPlayerExact(word);
        if (entity == null && CommandFence.isId(word)) {
            try {
                entity = Bukkit.getEntity(UUID.fromString(word));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        if (entity != null) return worlds.states().sameServer(world, entity.getWorld()) ? null : entity.getName();
        NamespacedKey key = word.matches("[a-z0-9_.:/-]+") ? NamespacedKey.fromString(word) : null;
        World named = key == null ? null : Bukkit.getWorld(key);
        return named == null || worlds.states().sameServer(world, named) ? null : worlds.of(named).title;
    }
}
