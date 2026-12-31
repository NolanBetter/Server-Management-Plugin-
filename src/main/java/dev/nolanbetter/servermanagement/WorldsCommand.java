package dev.nolanbetter.servermanagement;

import static io.papermc.paper.command.brigadier.Commands.argument;
import static io.papermc.paper.command.brigadier.Commands.literal;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.nolanbetter.servermanagement.bedrock.BedrockWorlds;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import dev.nolanbetter.servermanagement.world.WorldService;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

/** The /worlds command, which everybody can use. */
final class WorldsCommand {
    private final ServerManagement plugin;
    private final WorldService worlds;

    WorldsCommand(ServerManagement plugin) {
        this.plugin = plugin;
        this.worlds = plugin.worlds();
    }

    void register(Commands commands) {
        commands.register(literal("worlds")
            .requires(source -> source.getSender() instanceof Player)
            .executes(context -> run(context, this::open))
            .then(literal("list").executes(context -> run(context, this::list)))
            .then(literal("join").then(argument("world", StringArgumentType.greedyString())
                .suggests((context, builder) -> {
                    if (context.getSource().getSender() instanceof Player player) {
                        for (WorldInfo info : worlds.list(player)) {
                            if (info.title.toLowerCase(Locale.ROOT).startsWith(builder.getRemainingLowerCase()) && worlds.mayJoin(player, info)) builder.suggest(info.title);
                        }
                    }
                    return builder.buildFuture();
                })
                .executes(context -> run(context, player -> join(player, StringArgumentType.getString(context, "world"))))))
            .build(), "See, join and make worlds", List.of("world"));
    }

    private interface Action {
        void run(Player player);
    }

    private int run(CommandContext<CommandSourceStack> context, Action action) {
        if (!(context.getSource().getSender() instanceof Player player)) return 0;
        if (!worlds.available()) {
            player.sendMessage(Text.bad("Worlds need the Multiverse-Core plugin, and it isn't running."));
            return 0;
        }
        action.run(player);
        return Command.SINGLE_SUCCESS;
    }

    private void open(Player player) {
        // The floating menu doesn't show on Bedrock, so they get Bedrock's own kind of menu.
        if (plugin.isBedrock(player)) new BedrockWorlds(plugin, plugin.bedrock()).open(player);
        else plugin.menu().openWorlds(player);
    }

    private void list(Player player) {
        player.sendMessage(Text.info("Worlds:"));
        for (WorldInfo info : worlds.list(player)) {
            boolean open = worlds.mayJoin(player, info);
            Component line = Component.text("  " + info.title, open ? NamedTextColor.WHITE : NamedTextColor.DARK_GRAY)
                .append(Text.info(info.isFriendWorld() ? " by " + info.creator.name() : ""))
                .append(open ? Text.good(" [Join]").clickEvent(ClickEvent.runCommand("/worlds join " + info.title)) : Text.info(" (closed)"));
            player.sendMessage(line);
        }
    }

    private void join(Player player, String title) {
        WorldInfo info = worlds.byTitle(title);
        if (info == null) {
            player.sendMessage(Text.bad("There is no world called " + title + "."));
            return;
        }
        worlds.join(player, info, outcome -> player.sendMessage(outcome.ok() ? Text.good(outcome.message()) : Text.bad(outcome.message())));
    }
}
