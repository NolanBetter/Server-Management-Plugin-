package dev.nolanbetter.servermanagement;

import static dev.nolanbetter.servermanagement.ManagementCommand.by;
import static dev.nolanbetter.servermanagement.ManagementCommand.reply;
import static dev.nolanbetter.servermanagement.ManagementCommand.run;
import static dev.nolanbetter.servermanagement.ManagementCommand.sender;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static io.papermc.paper.command.brigadier.Commands.literal;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.nolanbetter.servermanagement.lag.Crowd;
import dev.nolanbetter.servermanagement.lag.LagService;
import dev.nolanbetter.servermanagement.lag.Limits;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;

/** The part of /sm that does what the Lag page does. */
final class LagCommand {
    private final LagService lag;

    LagCommand(ServerManagement plugin) {
        lag = plugin.lag();
    }

    LiteralArgumentBuilder<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> remove = literal("remove")
            .then(literal("fight_bots").executes(run(sender -> reply(sender, lag.clearBots(by(sender))))));
        for (Crowd kind : Crowd.values()) remove.then(literal(kind.id).executes(run(sender -> reply(sender, lag.clear(List.of(kind), by(sender))))));

        LiteralArgumentBuilder<CommandSourceStack> limits = literal("limits");
        for (Limits each : Limits.values()) {
            limits.then(literal(each.title().toLowerCase(Locale.ROOT)).executes(run(sender -> {
                lag.setLimits(each, by(sender));
                status(sender);
            })));
        }

        return literal("lag").executes(run(this::status)).then(remove).then(limits)
            .then(literal("machines").then(literal("on").executes(run(sender -> setMachines(sender, true)))).then(literal("off").executes(run(sender -> setMachines(sender, false)))))
            .then(literal("smartdistance").then(literal("on").executes(run(sender -> setSmart(sender, true)))).then(literal("off").executes(run(sender -> setSmart(sender, false)))))
            .then(literal("worlds").then(argument("chunks", IntegerArgumentType.integer(LagService.NEAREST, LagService.FARTHEST)).executes(context -> {
                lag.setFriendWorldDistance(IntegerArgumentType.getInteger(context, "chunks"), by(sender(context)));
                status(sender(context));
                return Command.SINGLE_SUCCESS;
            })))
            .then(literal("botscomeback").then(literal("on").executes(run(sender -> reply(sender, lag.setBotsComeBack(true, by(sender))))))
                .then(literal("off").executes(run(sender -> reply(sender, lag.setBotsComeBack(false, by(sender)))))))
            .then(literal("bots").then(argument("most", IntegerArgumentType.integer(0, LagService.MOST_BOTS)).executes(context -> {
                reply(sender(context), lag.setMostBots(IntegerArgumentType.getInteger(context, "most"), by(sender(context))));
                return Command.SINGLE_SUCCESS;
            })));
    }

    private void setMachines(CommandSender sender, boolean on) {
        lag.setStopsMachines(on, by(sender));
        status(sender);
    }

    private void setSmart(CommandSender sender, boolean on) {
        lag.setSmart(on, by(sender));
        status(sender);
    }

    private void status(CommandSender sender) {
        double tick = lag.tickMilliseconds();
        String busy = String.format(Locale.ROOT, "A tick takes %.1f ms. Over 50 is lag.", tick);
        sender.sendMessage(tick < 50 ? Text.good(busy) : Text.bad(busy));
        for (World world : Bukkit.getWorlds()) {
            if (!world.getPlayers().isEmpty()) sender.sendMessage(Text.info("  " + lag.title(world) + ": " + world.getPlayers().size() + " in it with bots, view distance "
                + world.getViewDistance() + (lag.isDistanceLowered() ? " until it is calm again" : "")));
        }
        StringBuilder totals = new StringBuilder("Fight Bots " + lag.bots());
        for (Map.Entry<Crowd, Integer> total : lag.totals().entrySet()) {
            if (total.getValue() > 0) totals.append(", ").append(total.getKey().title).append(' ').append(total.getValue());
        }
        sender.sendMessage(Text.info(totals.toString()));
        for (String place : lag.fullest(8)) sender.sendMessage(Text.info("  " + place));
        sender.sendMessage(Text.info("Limits: " + lag.limits().title().toLowerCase(Locale.ROOT) + ", stop lag machines: " + onOff(lag.stopsMachines())
            + ", smart distance: " + onOff(lag.isSmart()) + ", friends' worlds: " + lag.friendWorldDistance() + " chunks"
            + (lag.hasFightBot() ? ", most Fight Bots: " + (lag.mostBots() == 0 ? "no limit" : lag.mostBots()) : "")
            + (lag.botsComeBack() != null ? ", they come back after a restart: " + onOff(lag.botsComeBack()) : "")));
    }

    private static String onOff(boolean value) {
        return value ? "on" : "off";
    }
}
