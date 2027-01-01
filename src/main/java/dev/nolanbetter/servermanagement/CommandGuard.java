package dev.nolanbetter.servermanagement;

import dev.nolanbetter.servermanagement.world.WorldInfo;
import io.papermc.paper.event.player.PlayerSignCommandPreprocessEvent;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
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
    /** Every particle is drawn by the game of everybody nearby, and with enough of them that freezes. */
    private static final int MOST_PARTICLES = 5000;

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

    /** A sign runs its commands as whoever clicks it, so the owner first gets to see what a sign wants to do. */
    @EventHandler(priority = EventPriority.LOWEST)
    void onSignCommand(PlayerSignCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!rules.isOwner(player.getUniqueId()) || rules.allowed(null, Feature.COMMAND_BLOCKS, null)) return;
        if (!Trust.set(event.getSign().getBlock(), player.getUniqueId())) return;
        event.setCancelled(true);
        player.sendMessage(Text.info("This sign wants to run a command as you. Click it again if that is fine:"));
        for (Component line : event.getSign().getSide(event.getSide()).lines()) {
            ClickEvent click = line.clickEvent();
            if (click != null && click.payload() instanceof ClickEvent.Payload.Text text) player.sendMessage(Component.text(text.value()));
        }
    }

    private void checkPlayerCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        WorldInfo here = plugin.worlds().of(player.getWorld());
        // Commands can't reach out of a world, so what counts is the world the player is in.
        Feature blocked = scanner.findBlocked(event.getMessage(), feature -> rules.allowed(player, feature)
            // Attributes go back to normal when somebody leaves, so in their own world they can play with them.
            || feature == Feature.ATTRIBUTES && here.isFriendWorld() && plugin.worlds().mayCheat(player, here));
        if (blocked != null) {
            event.setCancelled(true);
            plugin.deny(player, blocked, "tried " + event.getMessage());
        } else if (CommandScanner.particles(event.getMessage()) > MOST_PARTICLES && !rules.isOwner(player.getUniqueId())) {
            event.setCancelled(true);
            player.sendActionBar(Text.bad("That many particles would freeze everybody's game"));
            plugin.denyLag("particles:" + player.getUniqueId(), player.getName(), "tried " + event.getMessage());
        }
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
