package dev.nolanbetter.servermanagement.bedrock;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.PlayerService.Person;
import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.Text;
import dev.nolanbetter.servermanagement.world.GameRuleList;
import dev.nolanbetter.servermanagement.world.Role;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import dev.nolanbetter.servermanagement.world.WorldInfo.Join;
import dev.nolanbetter.servermanagement.world.WorldInfo.Member;
import dev.nolanbetter.servermanagement.world.WorldInfo.Sky;
import dev.nolanbetter.servermanagement.world.WorldKind;
import dev.nolanbetter.servermanagement.world.WorldService;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.response.CustomFormResponse;

/** The /menu for Bedrock players, made of Bedrock's own forms because they can't see the floating one. */
public final class BedrockMenu {
    private static final List<GameMode> GAME_MODES = List.of(GameMode.SURVIVAL, GameMode.CREATIVE, GameMode.ADVENTURE);
    private static final List<Role> VISITOR_ROLES = List.of(Role.LOOK, Role.BUILD, Role.EVERYTHING);

    private final ServerManagement plugin;
    private final Bedrock bedrock;
    private final WorldService worlds;

    public BedrockMenu(ServerManagement plugin, Bedrock bedrock) {
        this.plugin = plugin;
        this.bedrock = bedrock;
        this.worlds = plugin.worlds();
    }

    // ---- home and the list ----

    public void home(Player player) {
        StringBuilder text = new StringBuilder();
        if (!plugin.news().isBlank()) text.append("News:\n").append(plugin.news()).append("\n\n");
        text.append("Online:\n");
        for (Person person : plugin.players().online()) {
            Player online = Bukkit.getPlayer(person.id());
            if (online != null) text.append(person.name()).append(" - ").append(worlds.of(online.getWorld()).title).append("\n");
        }
        text.append("\nYou played ").append(player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20 / 3600).append(" hours, died ")
            .append(player.getStatistic(Statistic.DEATHS)).append(" times and got ").append(player.getStatistic(Statistic.PLAYER_KILLS)).append(" player kills.");
        SimpleForm.Builder form = SimpleForm.builder().title("Home").content(text.toString());
        List<Runnable> actions = new ArrayList<>();
        form.button("Worlds");
        actions.add(() -> worlds(player));
        for (WorldInfo info : worlds.states().lastPlayed(player.getUniqueId()).stream().limit(3).toList()) {
            form.button("Join " + info.title + "\nLast played");
            actions.add(() -> join(player, info));
        }
        form.button("Make a world");
        actions.add(() -> create(player));
        show(player, form, actions);
    }

    public void worlds(Player player) {
        SimpleForm.Builder form = SimpleForm.builder().title("Worlds").content("Pick a world, or make your own.");
        List<Runnable> actions = new ArrayList<>();
        form.button("Make a world");
        actions.add(() -> create(player));
        for (WorldInfo info : worlds.list(player)) {
            int here = worlds.playersIn(info).size();
            String line = (info.isFriendWorld() ? "by " + info.creator.name() + ", " : "") + (here == 0 ? "nobody here" : here + " here");
            form.button(info.title + (worlds.mayJoin(player, info) ? "" : " (closed)") + "\n" + line);
            actions.add(() -> world(player, info));
        }
        form.button("Home");
        actions.add(() -> home(player));
        show(player, form, actions);
    }

    private void join(Player player, WorldInfo info) {
        worlds.join(player, info, outcome -> tell(player, outcome));
    }

    private void world(Player player, WorldInfo info) {
        StringBuilder text = new StringBuilder();
        if (info.isFriendWorld()) {
            text.append("Made by: ").append(info.creator.name())
                .append("\nType: ").append(info.kind.isEmpty() ? "?" : info.kind)
                .append("\nGame mode: ").append(nice(info.gameMode))
                .append("\nDifficulty: ").append(nice(info.difficulty))
                .append("\nCheats: ").append(info.cheats ? "on" : "off")
                .append("\nItems: ").append(info.ownInventory ? "only for this world" : "same as main world").append("\n");
        }
        List<Player> here = worlds.playersIn(info);
        text.append("Here now: ").append(here.isEmpty() ? "nobody" : String.join(", ", here.stream().map(Player::getName).toList()));
        SimpleForm.Builder form = SimpleForm.builder().title(info.title).content(text.toString());
        List<Runnable> actions = new ArrayList<>();
        if (worlds.mayJoin(player, info)) {
            form.button(here.contains(player) ? "Go to spawn" : "Join");
            actions.add(() -> join(player, info));
        }
        if (info.isFriendWorld() && worlds.mayManage(player, info)) {
            form.button("Settings");
            actions.add(() -> settings(player, info));
            form.button("Game rules");
            actions.add(() -> gameRules(player, info));
            form.button("Invite, op or ban a player");
            actions.add(() -> invite(player, info));
            for (var member : List.copyOf(info.members.entrySet())) {
                if (member.getValue().role() == Role.OP && !worlds.ownsWorld(player, info)) continue;
                form.button(member.getValue().name() + ": " + member.getValue().role().title + "\nTap to remove");
                actions.add(() -> {
                    info.members.remove(member.getKey());
                    update(info);
                    world(player, info);
                });
            }
            form.button("Set spawn where I am");
            actions.add(() -> tell(player, worlds.setSpawn(player, info)));
            if (worlds.ownsWorld(player, info)) {
                form.button("Copy this world");
                actions.add(() -> copy(player, info));
                if (worlds.canReset(info)) {
                    form.button("Reset this world");
                    actions.add(() -> reset(player, info));
                }
                form.button("Delete this world");
                actions.add(() -> delete(player, info));
            }
        }
        form.button("Back");
        actions.add(() -> worlds(player));
        show(player, form, actions);
    }

    /** Sends a list of buttons, each with something to do. */
    private void show(Player player, SimpleForm.Builder form, List<Runnable> actions) {
        form.validResultHandler(response -> onMainThread(player, actions.get(response.clickedButtonId())));
        bedrock.send(player.getUniqueId(), form);
    }

    // ---- making and changing ----

    private void create(Player player) {
        String problem = worlds.whyNoNewWorld(player);
        if (problem != null) {
            tell(player, new Outcome(false, problem));
            return;
        }
        WorldService.Plan plan = new WorldService.Plan();
        CustomForm.Builder form = CustomForm.builder().title("Make a world")
            .input("Name", "2 to 24 letters and numbers")
            .input("Seed", "Leave empty for a random one")
            .dropdown("Type", Arrays.stream(WorldKind.values()).map(kind -> kind.title).toList())
            .toggle("Villages and temples", true);
        plan.settings.cheats = false;
        addSettings(form, plan.settings);
        form.validResultHandler(response -> onMainThread(player, () -> {
            plan.title = text(response);
            plan.seed = text(response);
            plan.kind = WorldKind.values()[number(response)];
            plan.structures = toggle(response);
            readSettings(response, plan.settings);
            if (plan.settings.gameMode == GameMode.CREATIVE) plan.settings.cheats = true; // like in singleplayer
            tell(player, new Outcome(true, "Making " + plan.title + "..."));
            worlds.create(player, plan, outcome -> {
                tell(player, outcome);
                WorldInfo made = outcome.ok() ? worlds.byTitle(plan.title.strip()) : null;
                if (made != null && player.isOnline()) world(player, made);
            });
        }));
        bedrock.send(player.getUniqueId(), form);
    }

    private void settings(Player player, WorldInfo info) {
        CustomForm.Builder form = CustomForm.builder().title(info.title).input("Name", "", info.title);
        addSettings(form, info);
        form.validResultHandler(response -> onMainThread(player, () -> {
            if (!worlds.mayManage(player, info)) return;
            String title = text(response).strip();
            String problem = title.equals(info.title) ? null : worlds.checkTitle(title, info);
            if (problem == null) info.title = title;
            GameMode before = info.gameMode;
            readSettings(response, info);
            if (info.gameMode != before) worlds.gameModeChanged(info);
            update(info);
            tell(player, problem == null ? new Outcome(true, "Saved.") : new Outcome(false, problem));
        }));
        bedrock.send(player.getUniqueId(), form);
    }

    private static void addSettings(CustomForm.Builder form, WorldInfo info) {
        form.dropdown("Game mode", names(GAME_MODES, BedrockMenu::nice), Math.max(0, GAME_MODES.indexOf(info.gameMode)))
            .dropdown("Difficulty", names(List.of(Difficulty.values()), BedrockMenu::nice), info.difficulty.ordinal())
            .dropdown("Who can join", names(List.of(Join.values()), join -> join.title), info.join.ordinal())
            .dropdown("What visitors can do", names(VISITOR_ROLES, role -> role.title), Math.max(0, VISITOR_ROLES.indexOf(info.others)))
            .dropdown("Time", names(List.of(Sky.values()), sky -> sky.title), info.sky.ordinal())
            .toggle("Rain and storms", info.weather)
            .toggle("PvP", info.pvp)
            .toggle("Mobs appear", info.mobs)
            .toggle("Keep items on death", info.keepInventory)
            .toggle("Own Nether and End", info.portals)
            .toggle("Cheats (commands for you and ops)", info.cheats)
            .toggle("Everyone can switch game mode", info.everyoneSwitches)
            .toggle("Own inventory (needed for OP items)", info.ownInventory)
            .toggle("Chat stays in this world", info.ownChat)
            .slider("Player limit (0 is no limit)", 0, 20, 1, info.maxPlayers);
    }

    /** Reads the answers in the same order as addSettings asks them. */
    private static void readSettings(CustomFormResponse response, WorldInfo info) {
        info.gameMode = GAME_MODES.get(number(response));
        info.difficulty = Difficulty.values()[number(response)];
        info.join = Join.values()[number(response)];
        info.others = VISITOR_ROLES.get(number(response));
        info.sky = Sky.values()[number(response)];
        info.weather = toggle(response);
        info.pvp = toggle(response);
        info.mobs = toggle(response);
        info.keepInventory = toggle(response);
        info.portals = toggle(response);
        info.cheats = toggle(response);
        info.everyoneSwitches = toggle(response);
        info.ownInventory = toggle(response);
        info.ownChat = toggle(response);
        Float limit = response.next();
        info.maxPlayers = limit == null ? 0 : Math.round(limit);
    }

    private void invite(Player player, WorldInfo info) {
        List<Role> roles = new ArrayList<>(List.of(Role.LOOK, Role.BUILD, Role.EVERYTHING, Role.BANNED));
        if (worlds.ownsWorld(player, info)) roles.add(Role.OP);
        CustomForm.Builder form = CustomForm.builder().title(info.title)
            .input("Player name", "Bedrock names start with " + bedrock.prefix())
            .dropdown("They can", names(roles, role -> role == Role.LOOK ? "Look around" : role.title), 1);
        form.validResultHandler(response -> onMainThread(player, () -> {
            String name = text(response).strip();
            Role role = roles.get(number(response));
            plugin.players().find(name, person -> {
                if (!worlds.mayManage(player, info)) return;
                if (person == null) {
                    tell(player, new Outcome(false, "There is no account called " + name + "."));
                    return;
                }
                Member old = info.members.get(person.id());
                if (old != null && old.role() == Role.OP && !worlds.ownsWorld(player, info)) {
                    tell(player, new Outcome(false, "Only the creator can change what an op can do."));
                    return;
                }
                if (!info.madeBy(person.id())) info.members.put(person.id(), new Member(person.name(), role));
                update(info);
                world(player, info);
            });
        }));
        bedrock.send(player.getUniqueId(), form);
    }

    private void gameRules(Player player, WorldInfo info) {
        List<GameRule<?>> rules = GameRuleList.all();
        List<String> values = rules.stream().map(rule -> worlds.rule(info, rule)).toList();
        CustomForm.Builder form = CustomForm.builder().title(info.title + ": game rules");
        for (int i = 0; i < rules.size(); i++) {
            if (GameRuleList.isSwitch(rules.get(i))) form.toggle(GameRuleList.title(rules.get(i)), Boolean.parseBoolean(values.get(i)));
            else form.input(GameRuleList.title(rules.get(i)), "Number", values.get(i));
        }
        form.validResultHandler(response -> onMainThread(player, () -> {
            if (!worlds.mayManage(player, info)) return;
            int changed = 0;
            String wrong = null;
            for (int i = 0; i < rules.size(); i++) {
                GameRule<?> rule = rules.get(i);
                String value = GameRuleList.isSwitch(rule) ? String.valueOf(toggle(response)) : text(response).strip();
                if (value.equals(values.get(i))) continue;
                boolean fits = GameRuleList.isSwitch(rule) || value.matches("-?\\d{1,9}") && Integer.parseInt(value) <= GameRuleList.highest(rule);
                if (fits && worlds.setRule(info, rule, value)) changed++;
                else wrong = GameRuleList.title(rule) + " can't be " + value + ".";
            }
            tell(player, wrong != null ? new Outcome(false, wrong) : new Outcome(true, "Changed " + changed + (changed == 1 ? " game rule." : " game rules.")));
        }));
        bedrock.send(player.getUniqueId(), form);
    }

    private void copy(Player player, WorldInfo info) {
        CustomForm.Builder form = CustomForm.builder().title("Copy " + info.title).input("Name of the copy (everyone in it goes to the main world)", "2 to 24 letters and numbers");
        form.validResultHandler(response -> onMainThread(player, () -> {
            tell(player, new Outcome(true, "Copying " + info.title + "..."));
            worlds.copy(player, info, text(response), outcome -> tell(player, outcome));
        }));
        bedrock.send(player.getUniqueId(), form);
    }

    private void reset(Player player, WorldInfo info) {
        CustomForm.Builder form = CustomForm.builder().title("Start " + info.title + " over?")
            .input("Everything built here is gone forever. Type its name to go on", info.title)
            .input("Seed", "Leave empty for a random one", worlds.seed(info));
        form.validResultHandler(response -> onMainThread(player, () -> {
            if (!worlds.ownsWorld(player, info)) return;
            if (!text(response).strip().equalsIgnoreCase(info.title)) {
                tell(player, new Outcome(false, "That isn't its name, so nothing happened."));
                return;
            }
            worlds.reset(player, player.getName(), info, text(response).strip(), outcome -> tell(player, outcome));
        }));
        bedrock.send(player.getUniqueId(), form);
    }

    private void delete(Player player, WorldInfo info) {
        CustomForm.Builder form = CustomForm.builder().title("Delete " + info.title + " forever?")
            .input("Type its name to delete it", info.title);
        form.validResultHandler(response -> onMainThread(player, () -> {
            if (!worlds.ownsWorld(player, info)) return;
            tell(player, text(response).strip().equalsIgnoreCase(info.title) ? worlds.delete(info, player.getName())
                : new Outcome(false, "That isn't its name, so nothing was deleted."));
        }));
        bedrock.send(player.getUniqueId(), form);
    }

    // ---- helpers ----

    private void update(WorldInfo info) {
        worlds.changed(info);
        worlds.checkVisitors(info);
    }

    private void onMainThread(Player player, Runnable action) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) action.run();
        });
    }

    private static void tell(Player player, Outcome outcome) {
        if (player.isOnline()) player.sendMessage(outcome.ok() ? Text.good(outcome.message()) : Text.bad(outcome.message()));
    }

    private static String text(CustomFormResponse response) {
        String text = response.next();
        return text == null ? "" : text;
    }

    private static int number(CustomFormResponse response) {
        Integer picked = response.next();
        return picked == null ? 0 : picked;
    }

    private static boolean toggle(CustomFormResponse response) {
        return Boolean.TRUE.equals(response.<Boolean>next());
    }

    private static <T> List<String> names(List<T> options, Function<T, String> name) {
        return options.stream().map(name).toList();
    }

    private static String nice(Enum<?> value) {
        return value.name().charAt(0) + value.name().substring(1).toLowerCase(Locale.ROOT);
    }
}
