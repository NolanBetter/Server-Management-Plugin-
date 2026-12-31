package dev.nolanbetter.servermanagement;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

/**
 * Backs up the /op block. If somebody gets op in any way that didn't come from console,
 * the menu or an allowed player, it is taken away again within a second.
 */
public final class OpGuard {
    private final ServerManagement plugin;
    private final Rules rules;
    private boolean trusted;

    OpGuard(ServerManagement plugin) {
        this.plugin = plugin;
        this.rules = plugin.rules();
    }

    void start() {
        if (!rules.opsKnown()) {
            rules.approveOps(currentOps());
            String names = String.join(", ", Bukkit.getOperators().stream().map(plugin.players()::nameOf).sorted().toList());
            plugin.getLogger().info(names.isEmpty() ? "Nobody has op right now." : "Players who already have op and keep it for now: " + names);
        }
        Bukkit.getScheduler().runTaskTimer(plugin, this::check, 20, 20);
    }

    /** Accepts op changes made before the next tick. Called when somebody trusted runs a command. */
    public void trustThisTick() {
        if (trusted) return;
        trusted = true;
        Bukkit.getScheduler().runTask(plugin, () -> {
            trusted = false;
            rules.approveOps(currentOps());
        });
    }

    private void check() {
        if (trusted) return;
        if (!rules.protection() || rules.everyone(Feature.OP)) {
            rules.approveOps(currentOps());
            return;
        }
        Set<UUID> approved = Set.copyOf(rules.approvedOps());
        for (OfflinePlayer op : Bukkit.getOperators()) {
            if (approved.contains(op.getUniqueId())) continue;
            op.setOp(false);
            plugin.denyMachine(Feature.OP, "op:" + op.getUniqueId(), plugin.players().nameOf(op) + " got op without permission, so it was removed");
        }
        for (UUID owner : rules.ownerIds()) {
            OfflinePlayer player = Bukkit.getOfflinePlayer(owner);
            if (approved.contains(owner) && !player.isOp()) {
                player.setOp(true);
                plugin.denyMachine(Feature.OP, "deop:" + owner, "Someone took op from " + plugin.players().nameOf(player) + ", so it was given back");
            }
        }
    }

    private static Set<UUID> currentOps() {
        Set<UUID> ids = new HashSet<>();
        for (OfflinePlayer op : Bukkit.getOperators()) ids.add(op.getUniqueId());
        return ids;
    }
}
