package dev.nolanbetter.servermanagement;

import dev.nolanbetter.servermanagement.world.WorldInfo;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.CommandMinecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.event.server.ServerCommandEvent;

/** Stops commands typed by players and commands run by command blocks. */
final class CommandGuard implements Listener {
    private final ServerManagement plugin;
    private final Rules rules;
    private final CommandScanner scanner;

    CommandGuard(ServerManagement plugin) {
        this.plugin = plugin;
        this.rules = plugin.rules();
        this.scanner = new CommandScanner(rules::commands, CommandGuard::allNames);
    }

    CommandScanner scanner() {
        return scanner;
    }

    private static Set<String> allNames(String label) {
        Set<String> names = new HashSet<>();
        Command command = Bukkit.getCommandMap().getCommand(label);
        if (command != null) {
            names.add(CommandScanner.plainName(command.getName().toLowerCase(Locale.ROOT)));
            for (String alias : command.getAliases()) names.add(CommandScanner.plainName(alias.toLowerCase(Locale.ROOT)));
        }
        return names;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        checkPlayerCommand(event);
    }

    /** Checks again at the end, in case another plugin swapped the command for a different one. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    void onChangedPlayerCommand(PlayerCommandPreprocessEvent event) {
        checkPlayerCommand(event);
    }

    private void checkPlayerCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        WorldInfo here = plugin.worlds().of(player.getWorld());
        // Commands can't reach out of a world, so what counts is the world the player is in.
        Feature blocked = scanner.findBlocked(event.getMessage(), feature -> rules.allowed(player, feature)
            // Attributes go back to normal when somebody leaves, so in their own world they can play with them.
            || feature == Feature.ATTRIBUTES && here.isFriendWorld() && plugin.worlds().mayCheat(player, here));
        if (blocked == null) return;
        event.setCancelled(true);
        plugin.deny(player, blocked, "tried " + event.getMessage());
    }

    /** Runs last: whatever is still allowed here is about to happen, so an op change it makes is a real one. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onAllowedPlayerCommand(PlayerCommandPreprocessEvent event) {
        if (rules.allowed(event.getPlayer(), Feature.OP)) plugin.opGuard().trustThisTick();
        if (rules.isOwner(event.getPlayer().getUniqueId())) plugin.trustTeleports();
    }

    /** Hides blocked commands from tab completion. */
    @EventHandler
    void onCommandList(PlayerCommandSendEvent event) {
        Player player = event.getPlayer();
        WorldInfo here = plugin.worlds().of(player.getWorld());
        boolean attributes = here.isFriendWorld() && plugin.worlds().mayCheat(player, here);
        event.getCommands().removeIf(label -> scanner.isHidden(label, feature -> rules.allowed(player, feature) || feature == Feature.ATTRIBUTES && attributes));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    void onServerCommand(ServerCommandEvent event) {
        switch (event.getSender()) {
            case BlockCommandSender sender -> {
                Block block = sender.getBlock();
                if (!commandBlockMayRun(event.getCommand(), Trust.of(block))) {
                    event.setCancelled(true);
                    plugin.denyMachine(Feature.COMMAND_BLOCKS, "block:" + block.getLocation(), "A command block at "
                        + block.getWorld().getName() + " " + block.getX() + " " + block.getY() + " " + block.getZ()
                        + " tried to run /" + event.getCommand());
                }
            }
            case CommandMinecart cart -> {
                if (!commandBlockMayRun(event.getCommand(), Trust.of(cart))) {
                    event.setCancelled(true);
                    plugin.denyMachine(Feature.COMMAND_BLOCKS, "cart:" + cart.getUniqueId(), "A command block minecart at "
                        + cart.getLocation().getBlockX() + " " + cart.getLocation().getBlockY() + " " + cart.getLocation().getBlockZ()
                        + " tried to run /" + event.getCommand());
                }
            }
            default -> { // console or RCON
                plugin.opGuard().trustThisTick();
                plugin.trustTeleports();
            }
        }
    }

    /** A command block has the rights of whoever last placed or opened it. */
    private boolean commandBlockMayRun(String command, UUID editor) {
        return rules.allowed(editor, Feature.COMMAND_BLOCKS, null)
            && scanner.findBlocked(command, feature -> rules.allowed(editor, feature, null)) == null;
    }
}
