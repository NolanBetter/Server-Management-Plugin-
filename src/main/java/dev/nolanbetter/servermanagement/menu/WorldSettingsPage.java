package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.Text;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import dev.nolanbetter.servermanagement.world.WorldInfo.Join;
import dev.nolanbetter.servermanagement.world.WorldService;
import java.util.List;

/** Everything the creator of a world, or the server owner, can change about it. */
final class WorldSettingsPage implements Page {
    private static final float WIDTH = 168;
    private static final List<Integer> LIMITS = List.of(0, 2, 3, 4, 5, 8, 10, 15, 20);

    private final WorldInfo info;

    WorldSettingsPage(WorldInfo info) {
        this.info = info;
    }

    @Override
    public void draw(Ui ui, MenuSession session) {
        WorldService worlds = session.plugin.worlds();
        if (!worlds.mayManage(session.player, info)) { // given to somebody else in the meantime
            session.back();
            return;
        }
        ui.panel(36, 50, 568, 276);
        ui.button(46, 56, 50, 17, "< Back", session::back);
        ui.heading(4, 106, 61, info.title);
        ui.rectangle(3, 42, 78, 556, 1, Ui.LINE);
        ui.rectangle(3, 227, 86, 1, 230, Ui.LINE);
        ui.rectangle(3, 412, 86, 1, 230, Ui.LINE);
        drawVisitors(ui, session, worlds, 48);
        if (info.isFriendWorld()) drawWorld(ui, worlds, 236);
        else ui.text(4, 236, 88, 0.75f, Align.LEFT, "Your rules from the Rules tab count here.", Ui.DIM);
        drawMore(ui, session, worlds, 421);
    }

    private void drawVisitors(Ui ui, MenuSession session, WorldService worlds, float x) {
        ui.heading(4, x, 87, "Players");
        ui.text(4, x, 101, 0.75f, Align.LEFT, "Who can join", Ui.DIM);
        ui.button(x, 109, WIDTH, 17, info.join.title, () -> {
            info.join = Pages.next(info.join);
            // Only friends' worlds have a list of invited players.
            if (!info.isFriendWorld() && info.join == Join.INVITED) info.join = Join.NOBODY;
            worlds.changed(info);
            worlds.checkVisitors(info);
        });
        if (!info.isFriendWorld()) return;
        ui.text(4, x, 131, 0.75f, Align.LEFT, switch (info.others) {
            case BUILD -> "Visitors can build, but no TNT or mobs";
            case EVERYTHING -> "Visitors can build, use TNT, spawn mobs";
            default -> "Visitors can only walk around";
        }, Ui.DIM);
        ui.button(x, 139, WIDTH, 17, "Visitors Can: " + info.others.title, () -> {
            info.others = Pages.nextRole(info.others);
            worlds.changed(info);
        });
        ui.text(4, x, 161, 0.75f, Align.LEFT, "Who can switch with F3 + F4", Ui.DIM);
        ui.button(x, 169, WIDTH, 17, "Switch Mode: " + (info.everyoneSwitches ? "Everyone" : "Creator, Ops"), () -> {
            info.everyoneSwitches = !info.everyoneSwitches;
            worlds.changed(info);
        });
        ui.text(4, x, 191, 0.75f, Align.LEFT, info.ownChat ? "Chat stays inside this world" : "Chat is shared with all worlds", Ui.DIM);
        ui.button(x, 199, WIDTH, 17, "Chat: " + (info.ownChat ? "Only Here" : "Everyone"), () -> {
            info.ownChat = !info.ownChat;
            worlds.changed(info);
        });
        ui.button(x, 224, WIDTH, 17, "Player Limit: " + (info.maxPlayers == 0 ? "None" : info.maxPlayers), () -> {
            info.maxPlayers = LIMITS.get((LIMITS.indexOf(info.maxPlayers) + 1) % LIMITS.size());
            worlds.changed(info);
        });
        ui.button(x, 245, WIDTH, 17, "Invited, Ops, Banned (" + info.members.size() + ")...", () -> session.open(new WorldPlayersPage(info)));
    }

    private void drawWorld(Ui ui, WorldService worlds, float x) {
        ui.heading(4, x, 87, "World");
        float y = 101;
        ui.button(x, y, WIDTH, 17, "Game Mode: " + Pages.nice(info.gameMode), () -> {
            info.gameMode = Pages.nextGameMode(info.gameMode);
            worlds.gameModeChanged(info);
        });
        y += 21;
        y = toggle(ui, x, y, "Cheats", info.cheats, worlds, () -> info.cheats = !info.cheats);
        y = toggle(ui, x, y, "Own Inventory", info.ownInventory, worlds, () -> info.ownInventory = !info.ownInventory);
        y = option(ui, x, y, "Difficulty: " + Pages.nice(info.difficulty), worlds, () -> info.difficulty = Pages.next(info.difficulty));
        y = toggle(ui, x, y, "PvP", info.pvp, worlds, () -> info.pvp = !info.pvp);
        y = toggle(ui, x, y, "Mobs Appear", info.mobs, worlds, () -> info.mobs = !info.mobs);
        y = toggle(ui, x, y, "Keep Items On Death", info.keepInventory, worlds, () -> info.keepInventory = !info.keepInventory);
        y = option(ui, x, y, "Time: " + info.sky.title, worlds, () -> {
            info.sky = Pages.next(info.sky);
            info.rules.remove("advance_time");
        });
        y = toggle(ui, x, y, "Rain And Storms", info.weather, worlds, () -> info.weather = !info.weather);
        if (info.environment == org.bukkit.World.Environment.NORMAL) {
            toggle(ui, x, y, "Own Nether And End", info.portals, worlds, () -> info.portals = !info.portals);
        }
    }

    private void drawMore(Ui ui, MenuSession session, WorldService worlds, float x) {
        ui.heading(4, x, 87, "More");
        String by = session.player.getName();
        float y = 101;
        ui.button(x, y, WIDTH, 17, "Game Rules...", () -> session.open(new GameRulesPage(info)));
        ui.button(x, y += 21, WIDTH, 17, "Rename...", () -> Prompt.text(session, "Rename " + info.title, "World name", info.title, 24, title -> {
            String problem = worlds.checkTitle(title, info);
            if (problem != null) {
                session.toast(new Outcome(false, problem));
                return;
            }
            info.title = title;
            worlds.changed(info);
        }));
        ui.button(x, y += 21, WIDTH, 17, "Set Spawn Where I Am", () -> session.toast(worlds.setSpawn(session.player, info)));
        ui.button(x, y += 21, WIDTH, 17, "New Photo", () -> session.toast(worlds.newPhoto(info)));
        if (!info.isFriendWorld()) return;
        if (session.plugin.rules().isOwner(session.player.getUniqueId())) {
            ui.button(x, y += 21, WIDTH, 17, "Change Creator...",
                () -> Pages.askForPlayer(session, "Who gets " + info.title + "?", person -> session.toast(worlds.give(info, person, by))));
        }
        if (!worlds.ownsWorld(session.player, info)) {
            ui.text(4, x, 303, 0.75f, Align.LEFT, "Only the creator can copy, reset or delete it.", Ui.DIM);
            return;
        }
        ui.button(x, 248, WIDTH, 17, "Copy World...", () -> Prompt.text(session, "Copy " + info.title + " (everyone in it goes to the main world)",
            "Name of the copy", FontWidth.fit(info.title, 100) + " 2", 24, title -> {
                session.toast(new Outcome(true, "Copying " + info.title + "..."));
                worlds.copy(session.player, info, title, outcome -> tell(session, outcome));
            }));
        ui.button(x, 269, WIDTH, 17, "Reset World...", Ui.WARN, false, () -> {
            if (!worlds.canReset(info)) {
                session.toast(new Outcome(false, "This world came from another plugin, so it can't be made again."));
                return;
            }
            Prompt.confirm(session, "Start " + info.title + " over?", "Everything built here is gone forever. Type its name to go on.", "Reset",
                "Seed (empty for a random one)", worlds.seed(info), (typed, seed) -> {
                    if (!isName(session, typed)) return;
                    session.toast(new Outcome(true, "Making " + info.title + " again..."));
                    worlds.reset(session.player, by, info, seed, outcome -> tell(session, outcome));
                });
        });
        ui.button(x, 290, WIDTH, 17, "Delete World...", Ui.BAD, false, () ->
            Prompt.text(session, "Delete " + info.title + " forever? Type its name.", "World name", "", 24, typed -> {
                if (!isName(session, typed)) return;
                Outcome outcome = worlds.delete(info, by);
                if (!session.isClosed() && outcome.ok()) {
                    session.back();
                    session.back();
                }
                tell(session, outcome);
            }));
    }

    private boolean isName(MenuSession session, String typed) {
        if (typed.equalsIgnoreCase(info.title)) return true;
        session.toast(new Outcome(false, "That isn't its name, so nothing happened."));
        return false;
    }

    /** In the menu, or in chat if it closed because they were sent out of the world. */
    private static void tell(MenuSession session, Outcome outcome) {
        if (!session.isClosed()) session.toast(outcome);
        else if (session.player.isOnline()) session.player.sendMessage(outcome.ok() ? Text.good(outcome.message()) : Text.bad(outcome.message()));
    }

    private float option(Ui ui, float x, float y, String label, WorldService worlds, Runnable change) {
        ui.button(x, y, WIDTH, 17, label, () -> {
            change.run();
            worlds.changed(info);
        });
        return y + 21;
    }

    private float toggle(Ui ui, float x, float y, String label, boolean on, WorldService worlds, Runnable change) {
        ui.button(x, y, WIDTH, 17, label + ": " + (on ? "ON" : "OFF"), on ? Ui.GOOD : Ui.WHITE, false, () -> {
            change.run();
            worlds.changed(info);
        });
        return y + 21;
    }
}
