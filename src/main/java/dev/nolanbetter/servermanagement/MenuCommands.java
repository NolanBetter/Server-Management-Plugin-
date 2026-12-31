package dev.nolanbetter.servermanagement;

import static io.papermc.paper.command.brigadier.Commands.argument;
import static io.papermc.paper.command.brigadier.Commands.literal;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.nolanbetter.servermanagement.bedrock.BedrockMenu;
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

/** /menu and /worlds, which everybody can use. */
final class MenuCommands {
    private final ServerManagement plugin;
    private final WorldService worlds;

    MenuCommands(ServerManagement plugin) {
        this.plugin = plugin;
        this.worlds = plugin.worlds();
    }

    void register(Commands commands) {
        commands.register(literal("menu")
            .requires(source -> source.getSender() instanceof Player)
            .executes(context -> run(context, player -> openHome(plugin, player)))
            .build(), "Open the home menu");
        commands.register(literal("worlds")
            .requires(source -> source.getSender() instanceof Player)
            .executes(context -> run(context, this::openWorlds))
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
        action.run(player);
        return Command.SINGLE_SUCCESS;
    }

    /** The floating menu doesn't show on Bedrock, so they get Bedrock's own kind of menu. */
    static void openHome(ServerManagement plugin, Player player) {
        if (plugin.isBedrock(player)) new BedrockMenu(plugin, plugin.bedrock()).home(player);
        else plugin.menu().openHome(player);
    }

    private void openWorlds(Player player) {
        if (plugin.isBedrock(player)) new BedrockMenu(plugin, plugin.bedrock()).worlds(player);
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
        plugin.menu().close(player);
        worlds.join(player, info, outcome -> player.sendMessage(outcome.ok() ? Text.good(outcome.message()) : Text.bad(outcome.message())));
    }
}
