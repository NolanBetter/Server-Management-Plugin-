package dev.nolanbetter.servermanagement;

import static io.papermc.paper.command.brigadier.Commands.argument;
import static io.papermc.paper.command.brigadier.Commands.literal;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.PlayerService.Person;
import dev.nolanbetter.servermanagement.Rules.Access;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Player;

/** The /sm command. Everything in the menu can also be done here, so it works from console. */
final class ManagementCommand {
    private final ServerManagement plugin;
    private final Rules rules;
    private final PlayerService players;

    ManagementCommand(ServerManagement plugin) {
        this.plugin = plugin;
        this.rules = plugin.rules();
        this.players = plugin.players();
    }

    void register(Commands commands) {
        LiteralArgumentBuilder<CommandSourceStack> root = literal("sm")
            .requires(source -> mayUse(source.getSender()))
            .executes(run(this::openMenu));

        root.then(literal("help").executes(run(this::help)));
        root.then(literal("menu").executes(run(this::openMenu)));
        root.then(literal("status").executes(run(this::status)));
        root.then(literal("protection")
            .then(literal("on").executes(run(sender -> setProtection(sender, true))))
            .then(literal("off").executes(run(sender -> setProtection(sender, false)))));

        root.then(literal("rule").then(featureArgument(false)
            .then(literal("owner").executes(rule(false)))
            .then(literal("everyone").executes(rule(true)))));
        root.then(access("allow", Access.ALLOWED));
        root.then(access("block", Access.BLOCKED));
        root.then(access("reset", Access.DEFAULT));

        root.then(literal("list")
            .then(literal("online").executes(run(sender -> list(sender, "Online", names(players.online())))))
            .then(literal("whitelist").executes(run(sender -> list(sender, "Whitelisted", names(players.whitelisted())))))
            .then(literal("ops").executes(run(sender -> list(sender, "Has op", names(players.ops())))))
            .then(literal("exceptions").executes(run(this::listExceptions)))
            .then(literal("banned").executes(run(this::listBans))));
        root.then(literal("player").then(playerArgument(this::everyoneKnown).executes(withPlayer((sender, person) -> {
            describe(sender, person);
            return null;
        }))));

        root.then(literal("kick").then(playerArgument(() -> names(players.online()))
            .executes(withPlayer((sender, person) -> players.kick(person, "", by(sender))))
            .then(argument("reason", StringArgumentType.greedyString())
                .executes(context -> act(context, person -> players.kick(person, text(context, "reason"), by(sender(context))))))));
        root.then(literal("ban").then(playerArgument(this::everyoneKnown)
            .executes(withPlayer((sender, person) -> players.ban(person, null, "", by(sender))))
            .then(argument("time and reason", StringArgumentType.greedyString())
                .suggests(suggest(() -> List.of("forever", "1h", "1d", "7d", "30d")))
                .executes(context -> act(context, person -> ban(person, text(context, "time and reason"), by(sender(context))))))));
        root.then(literal("unban").then(playerArgument(() -> {
            List<String> banned = new ArrayList<>(players.bans().stream().map(ban -> ban.person().name()).toList());
            players.ipBans().forEach(ban -> banned.add(ban.address()));
            return banned;
        }).executes(this::unban)));
        root.then(literal("op").then(playerArgument(this::everyoneKnown)
            .executes(withPlayer((sender, person) -> players.setOp(person, true, by(sender))))));
        root.then(literal("deop").then(playerArgument(() -> names(players.ops()))
            .executes(withPlayer((sender, person) -> players.setOp(person, false, by(sender))))));
        root.then(literal("whitelist")
            .then(literal("on").executes(run(sender -> reply(sender, players.setWhitelistOn(true, by(sender))))))
            .then(literal("off").executes(run(sender -> reply(sender, players.setWhitelistOn(false, by(sender))))))
            .then(literal("add").then(playerArgument(this::everyoneKnown)
                .executes(withPlayer((sender, person) -> players.setWhitelisted(person, true, by(sender))))))
            .then(literal("remove").then(playerArgument(() -> names(players.whitelisted()))
                .executes(withPlayer((sender, person) -> players.setWhitelisted(person, false, by(sender)))))));

        root.then(literal("world")
            .then(literal("list").executes(run(this::listWorlds)))
            .then(literal("access").then(worldArgument()
                .then(literal("everyone").executes(context -> setAccess(context, WorldInfo.Join.EVERYONE)))
                .then(literal("invited").executes(context -> setAccess(context, WorldInfo.Join.INVITED)))
                .then(literal("nobody").executes(context -> setAccess(context, WorldInfo.Join.NOBODY)))))
            .then(literal("give").then(worldArgument().then(playerArgument(this::everyoneKnown).executes(context -> {
                WorldInfo info = world(context);
                return info == null ? 0 : act(context, person -> plugin.worlds().give(info, person, by(sender(context))));
            }))))
            .then(literal("delete").then(worldArgument().then(literal("confirm").executes(context -> {
                WorldInfo info = world(context);
                if (info == null) return 0;
                reply(sender(context), plugin.worlds().delete(info, by(sender(context))));
                return Command.SINGLE_SUCCESS;
            })))));

        root.then(literal("log").executes(run(sender -> log(sender, 10)))
            .then(argument("lines", IntegerArgumentType.integer(1, 100))
                .executes(context -> {
                    log(sender(context), IntegerArgumentType.getInteger(context, "lines"));
                    return Command.SINGLE_SUCCESS;
                })));
        root.then(literal("update")
            .executes(run(sender -> update(sender, true)))
            .then(literal("check").executes(run(sender -> update(sender, false))))
            .then(literal("install").executes(run(sender -> update(sender, true)))));
        root.then(literal("reload").executes(run(sender -> {
            plugin.reload();
            sender.sendMessage(Text.good("Loaded config.yml again."));
        })));
        // Only console can hand out ownership, so nobody can take it over in game.
        root.then(literal("owner").requires(source -> isConsole(source.getSender()))
            .then(literal("list").executes(run(sender -> list(sender, "Owners", rules.ownerNames()))))
            .then(literal("add").then(argument("name", StringArgumentType.word()).executes(context -> owner(context, true))))
            .then(literal("remove").then(argument("name", StringArgumentType.word())
                .suggests(suggest(rules::ownerNames)).executes(context -> owner(context, false)))));

        commands.register(root.build(), "Open the server management menu", List.of("servermanagement"));
    }

    /** Checks the real sender, so "/execute as Funnyfam14 run sm" doesn't get a friend in. */
    private boolean mayUse(CommandSender sender) {
        return isConsole(sender) || sender instanceof Player player && rules.isOwner(player.getUniqueId());
    }

    private static boolean isConsole(CommandSender sender) {
        return sender instanceof ConsoleCommandSender || sender instanceof RemoteConsoleCommandSender;
    }

    /** The menu for Java players, and the list of commands for everyone who can't see it. */
    private void openMenu(CommandSender sender) {
        if (sender instanceof Player player && !plugin.isBedrock(player)) plugin.menu().openManagement(player);
        else help(sender);
    }

    // ---- output ----

    private void help(CommandSender sender) {
        sender.sendMessage(Text.good("ServerManagement " + plugin.updater().version()));
        String[][] lines = {
            {"sm", "open the menu (in game)"},
            {"sm status", "show every rule"},
            {"sm rule <thing> owner|everyone", "who can use it"},
            {"sm allow|block|reset <player> <thing|all>", "one player"},
            {"sm protection on|off", "turn all rules on or off"},
            {"sm list online|banned|whitelist|ops|exceptions", "show a list"},
            {"sm player <player>", "everything about one player"},
            {"sm kick <player> [reason]", ""},
            {"sm ban <player> [time] [reason]", "like: sm ban Bob 7d griefing"},
            {"sm unban <player>", ""},
            {"sm op|deop <player>", ""},
            {"sm whitelist on|off|add|remove [player]", ""},
            {"sm world list", "every world and who made it"},
            {"sm world access <world> everyone|invited|nobody", "who can join"},
            {"sm world give <world> <player>", "change who manages it"},
            {"sm world delete <world> confirm", "gone forever"},
            {"sm log [lines]", "what was blocked or changed"},
            {"sm update", "get the newest version now"},
            {"sm owner list|add|remove [name]", "console only"},
        };
        for (String[] line : lines) {
            sender.sendMessage(Component.text(line[0], NamedTextColor.WHITE)
                .append(Component.text(line[1].isEmpty() ? "" : "  - " + line[1], NamedTextColor.GRAY)));
        }
        sender.sendMessage(Text.info("Things: " + String.join(", ", java.util.Arrays.stream(Feature.values()).map(feature -> feature.id).toList())));
    }

    private void status(CommandSender sender) {
        sender.sendMessage(rules.protection() ? Text.good("Protection is on.") : Text.bad("Protection is off, so every rule is ignored."));
        for (Feature feature : Feature.values()) {
            long exceptions = rules.exceptionCount(feature);
            sender.sendMessage(Component.text(feature.id + ": ", NamedTextColor.WHITE)
                .append(rules.everyone(feature) ? Text.bad("everyone") : Text.good("owner"))
                .append(Text.info(exceptions == 0 ? "" : " (" + exceptions + (exceptions == 1 ? " exception)" : " exceptions)"))));
        }
        sender.sendMessage(Text.info("Whitelist: " + (Bukkit.hasWhitelist() ? "on" : "off") + ". Updates: " + plugin.updater().status()));
    }

    private void list(CommandSender sender, String title, List<String> names) {
        sender.sendMessage(Text.info(title + " (" + names.size() + "): " + (names.isEmpty() ? "nobody" : String.join(", ", names))));
    }

    private void listBans(CommandSender sender) {
        List<PlayerService.Ban> bans = players.bans();
        sender.sendMessage(Text.info("Banned (" + bans.size() + ")" + (bans.isEmpty() ? ": nobody" : ":")));
        for (PlayerService.Ban ban : bans) sender.sendMessage(Text.info("  " + ban.person().name() + " - " + describe(ban)));
        for (PlayerService.IpBan ban : players.ipBans()) sender.sendMessage(Text.info("  IP " + ban.address() + " - " + ban.reason()));
    }

    static String describe(PlayerService.Ban ban) {
        String left = ban.expires() == null ? "forever" : Durations.format(Duration.between(Instant.now(), ban.expires().toInstant())) + " left";
        return left + ", by " + ban.source() + ": " + ban.reason();
    }

    private void listExceptions(CommandSender sender) {
        if (rules.exceptions().isEmpty()) sender.sendMessage(Text.info("No players have their own rules."));
        rules.exceptions().forEach((id, entry) -> sender.sendMessage(Text.info(entry.name() + ": " + describe(entry))));
    }

    private static String describe(Rules.Exceptions entry) {
        return String.join(", ", entry.access().entrySet().stream()
            .map(access -> access.getKey().id + " " + access.getValue().name().toLowerCase(Locale.ROOT)).toList());
    }

    private void describe(CommandSender sender, Person person) {
        OfflinePlayer player = Bukkit.getOfflinePlayer(person.id());
        PlayerService.Ban ban = players.banOf(person.id());
        Rules.Exceptions exceptions = rules.exceptions().get(person.id());
        sender.sendMessage(Component.text(person.name(), NamedTextColor.WHITE)
            .append(player.isOnline() ? Text.good(" online") : Text.info(" offline")));
        sender.sendMessage(Text.info("Op: " + yesNo(player.isOp()) + "  Whitelisted: " + yesNo(player.isWhitelisted())
            + "  Banned: " + (ban == null ? "no" : describe(ban))));
        if (rules.isOwner(person.id())) sender.sendMessage(Text.info("Owner, so every rule is open to them."));
        else sender.sendMessage(Text.info("Own rules: " + (exceptions == null ? "none" : describe(exceptions))));
    }

    private static String yesNo(boolean value) {
        return value ? "yes" : "no";
    }

    private void log(CommandSender sender, int lines) {
        List<ActivityLog.Entry> entries = plugin.activity().entries();
        if (entries.isEmpty()) sender.sendMessage(Text.info("Nothing has happened yet."));
        for (ActivityLog.Entry entry : entries.subList(0, Math.min(lines, entries.size())).reversed()) {
            sender.sendMessage(Text.info(Durations.format(Duration.between(entry.time(), Instant.now())) + " ago  ")
                .append(entry.blocked() ? Text.bad("blocked ") : Text.good("changed "))
                .append(Component.text(entry.who() + ": " + entry.what(), NamedTextColor.WHITE)));
        }
    }

    // ---- actions ----

    private void setProtection(CommandSender sender, boolean on) {
        rules.setProtection(on);
        plugin.activity().add(by(sender), "turned protection " + (on ? "on" : "off"), false);
        sender.sendMessage(on ? Text.good("Protection is on.") : Text.bad("Protection is off. Everyone can use everything their op allows."));
    }

    private Command<CommandSourceStack> rule(boolean everyone) {
        return context -> {
            Feature feature = feature(context);
            if (feature == null) return 0;
            rules.setEveryone(feature, everyone);
            plugin.activity().add(by(sender(context)), "set " + feature.title + " to " + (everyone ? "everyone" : "owner only"), false);
            sender(context).sendMessage(Text.good(feature.title + ": " + (everyone ? "everyone can use it." : "only " + rules.ownerLabel() + " can use it.")));
            return Command.SINGLE_SUCCESS;
        };
    }

    private LiteralArgumentBuilder<CommandSourceStack> access(String name, Access access) {
        return literal(name).then(playerArgument(this::everyoneKnown).then(featureArgument(true).executes(context -> {
            boolean all = text(context, "thing").equalsIgnoreCase("all");
            Feature single = all ? null : feature(context);
            if (!all && single == null) return 0;
            List<Feature> features = all ? List.of(Feature.values()) : List.of(single);
            return act(context, person -> {
                rules.setAccess(person.id(), person.name(), features, access);
                String what = all ? "everything" : single.title;
                String did = switch (access) {
                    case ALLOWED -> person.name() + " is allowed to use " + what + ".";
                    case BLOCKED -> person.name() + " is blocked from " + what + ".";
                    case DEFAULT -> person.name() + " follows the normal rule for " + what + " again.";
                };
                plugin.activity().add(by(sender(context)), did, false);
                return Outcome.good(did);
            });
        })));
    }

    /** Text after the player is "[time] [reason]". Without a time the ban is forever. */
    private Outcome ban(Person person, String details, String by) {
        String[] parts = details.split(" ", 2);
        Duration duration = Durations.parse(parts[0]);
        if (duration != null || Durations.isForever(parts[0])) {
            return players.ban(person, duration, parts.length > 1 ? parts[1] : "", by);
        }
        return players.ban(person, null, details, by);
    }

    private int unban(CommandContext<CommandSourceStack> context) {
        String name = text(context, "player");
        if (players.ipBans().stream().anyMatch(ban -> ban.address().equals(name))) {
            reply(sender(context), players.unbanIp(name, by(sender(context))));
            return Command.SINGLE_SUCCESS;
        }
        return act(context, person -> players.unban(person, by(sender(context))));
    }

    private void update(CommandSender sender, boolean install) {
        sender.sendMessage(Text.info("Checking GitHub..."));
        plugin.updater().check(install, message -> sender.sendMessage(Text.info(message)));
    }

    private int owner(CommandContext<CommandSourceStack> context, boolean add) {
        String name = text(context, "name");
        boolean changed = add ? rules.addOwner(name) : rules.removeOwner(name);
        if (changed) {
            plugin.reload();
            plugin.activity().add("Console", (add ? "made " : "removed ") + name + (add ? " an owner" : " as an owner"), false);
        }
        sender(context).sendMessage(changed ? Text.good(name + (add ? " is now an owner." : " is no longer an owner."))
            : Text.bad(name + (add ? " is already an owner." : " is not an owner.")));
        return changed ? Command.SINGLE_SUCCESS : 0;
    }

    private void listWorlds(CommandSender sender) {
        if (!plugin.worlds().available()) sender.sendMessage(Text.bad("Worlds need the Multiverse-Core plugin."));
        for (WorldInfo info : plugin.worlds().list(sender instanceof Player player ? player : null)) {
            sender.sendMessage(Component.text(info.name, NamedTextColor.WHITE).append(Text.info("  " + info.title
                + (info.isFriendWorld() ? ", by " + info.creator.name() : "") + ", join: " + info.join.name().toLowerCase(Locale.ROOT)
                + ", " + plugin.worlds().playersIn(info).size() + " there")));
        }
    }

    private int setAccess(CommandContext<CommandSourceStack> context, WorldInfo.Join join) {
        WorldInfo info = world(context);
        if (info == null) return 0;
        info.join = join;
        plugin.worlds().changed(info);
        plugin.worlds().checkVisitors(info);
        plugin.activity().add(by(sender(context)), "set who can join " + info.title + " to " + join.title.toLowerCase(Locale.ROOT), false);
        sender(context).sendMessage(Text.good("Who can join " + info.title + ": " + join.title.toLowerCase(Locale.ROOT) + "."));
        return Command.SINGLE_SUCCESS;
    }

    // ---- small helpers ----

    private RequiredArgumentBuilder<CommandSourceStack, String> worldArgument() {
        return argument("world", StringArgumentType.string()).suggests(suggest(() -> plugin.worlds().all().stream().map(info -> info.name).toList()));
    }

    private @org.jspecify.annotations.Nullable WorldInfo world(CommandContext<CommandSourceStack> context) {
        WorldInfo info = plugin.worlds().byTitle(text(context, "world"));
        if (info == null) sender(context).sendMessage(Text.bad("There is no world called " + text(context, "world") + ". Try \"sm world list\"."));
        return info;
    }

    private static Command<CommandSourceStack> run(Consumer<CommandSender> action) {
        return context -> {
            action.accept(sender(context));
            return Command.SINGLE_SUCCESS;
        };
    }

    private Command<CommandSourceStack> withPlayer(BiFunction<CommandSender, Person, Outcome> action) {
        return context -> act(context, person -> action.apply(sender(context), person));
    }

    /** Finds the player named in the command, does the action and answers. */
    private int act(CommandContext<CommandSourceStack> context, java.util.function.Function<Person, Outcome> action) {
        CommandSender sender = sender(context);
        String name = text(context, "player");
        players.find(name, person -> {
            if (person == null) {
                sender.sendMessage(Text.bad("There is no account called " + name + "."));
                return;
            }
            Outcome outcome = action.apply(person);
            if (outcome != null) reply(sender, outcome);
        });
        return Command.SINGLE_SUCCESS;
    }

    private static void reply(CommandSender sender, Outcome outcome) {
        sender.sendMessage(outcome.ok() ? Text.good(outcome.message()) : Text.bad(outcome.message()));
    }

    private static CommandSender sender(CommandContext<CommandSourceStack> context) {
        return context.getSource().getSender();
    }

    private static String by(CommandSender sender) {
        return sender instanceof Player player ? player.getName() : "Console";
    }

    private static String text(CommandContext<CommandSourceStack> context, String name) {
        return StringArgumentType.getString(context, name);
    }

    private static @org.jspecify.annotations.Nullable Feature feature(CommandContext<CommandSourceStack> context) {
        Feature feature = Feature.byId(text(context, "thing"));
        if (feature == null) {
            sender(context).sendMessage(Text.bad("I don't know \"" + text(context, "thing") + "\". Pick one of: "
                + String.join(", ", java.util.Arrays.stream(Feature.values()).map(entry -> entry.id).toList())));
        }
        return feature;
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> featureArgument(boolean withAll) {
        return argument("thing", StringArgumentType.word()).suggests(suggest(() -> {
            List<String> names = new ArrayList<>(java.util.Arrays.stream(Feature.values()).map(feature -> feature.id).toList());
            if (withAll) names.add("all");
            return names;
        }));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> playerArgument(Supplier<Collection<String>> names) {
        return argument("player", StringArgumentType.word()).suggests(suggest(names));
    }

    private static SuggestionProvider<CommandSourceStack> suggest(Supplier<? extends Collection<String>> names) {
        return (context, builder) -> {
            for (String name : names.get()) {
                if (name.toLowerCase(Locale.ROOT).startsWith(builder.getRemainingLowerCase())) builder.suggest(name);
            }
            return builder.buildFuture();
        };
    }

    private static List<String> names(List<Person> people) {
        return people.stream().map(Person::name).toList();
    }

    private Collection<String> everyoneKnown() {
        java.util.Set<String> names = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.addAll(names(players.online()));
        names.addAll(names(players.whitelisted()));
        names.addAll(names(players.ops()));
        rules.exceptions().values().forEach(entry -> names.add(entry.name()));
        return names;
    }
}
