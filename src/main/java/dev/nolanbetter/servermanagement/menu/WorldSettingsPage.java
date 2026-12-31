package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import dev.nolanbetter.servermanagement.world.WorldInfo.Join;
import dev.nolanbetter.servermanagement.world.WorldService;

/** Everything the creator of a world, or the server owner, can change about it. */
final class WorldSettingsPage implements Page {
    private static final float WIDTH = 168;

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
        ui.heading(4, x, 87, "Visitors");
        ui.text(4, x, 103, "Who can join", Ui.DIM);
        ui.button(x, 114, WIDTH, 17, info.join.title, () -> {
            info.join = Pages.next(info.join);
            // Only friends' worlds have a list of invited players.
            if (!info.isFriendWorld() && info.join == Join.INVITED) info.join = Join.NOBODY;
            worlds.changed(info);
            worlds.checkVisitors(info);
        });
        if (!info.isFriendWorld()) return;
        ui.text(4, x, 141, "What they can do", Ui.DIM);
        ui.button(x, 152, WIDTH, 17, info.others.title, () -> {
            info.others = Pages.nextRole(info.others);
            worlds.changed(info);
        });
        String[] help = switch (info.others) {
            case BUILD -> new String[] {"Visitors can build and break,", "but not use TNT or spawn mobs."};
            case EVERYTHING -> new String[] {"Visitors can build, use TNT", "and spawn mobs here."};
            default -> new String[] {"Visitors can walk around, but", "not change anything."};
        };
        ui.text(4, x, 175, 0.75f, Align.LEFT, help[0], Ui.DIM);
        ui.text(4, x, 184, 0.75f, Align.LEFT, help[1], Ui.DIM);
        ui.button(x, 202, WIDTH, 17, "Invited Players (" + info.members.size() + ")...", () -> session.open(new WorldPlayersPage(info)));
    }

    private void drawWorld(Ui ui, WorldService worlds, float x) {
        ui.heading(4, x, 87, "World");
        float y = 103;
        y = option(ui, x, y, "Game Mode: " + Pages.nice(info.gameMode), worlds, () -> info.gameMode = Pages.nextGameMode(info.gameMode));
        y = option(ui, x, y, "Difficulty: " + Pages.nice(info.difficulty), worlds, () -> info.difficulty = Pages.next(info.difficulty));
        y = toggle(ui, x, y, "PvP", info.pvp, worlds, () -> info.pvp = !info.pvp);
        y = toggle(ui, x, y, "Mobs Appear", info.mobs, worlds, () -> info.mobs = !info.mobs);
        y = toggle(ui, x, y, "Keep Items On Death", info.keepInventory, worlds, () -> info.keepInventory = !info.keepInventory);
        y = option(ui, x, y, "Time: " + info.sky.title, worlds, () -> info.sky = Pages.next(info.sky));
        y = toggle(ui, x, y, "Rain And Storms", info.weather, worlds, () -> info.weather = !info.weather);
        toggle(ui, x, y, "Own Nether And End", info.portals, worlds, () -> info.portals = !info.portals);
    }

    private void drawMore(Ui ui, MenuSession session, WorldService worlds, float x) {
        ui.heading(4, x, 87, "More");
        String by = session.player.getName();
        ui.button(x, 103, WIDTH, 17, "Rename...", () -> Prompt.text(session, "Rename " + info.title, "World name", info.title, 24, title -> {
            String problem = worlds.checkTitle(title, info);
            if (problem != null) {
                session.toast(new Outcome(false, problem));
                return;
            }
            info.title = title;
            worlds.changed(info);
        }));
        ui.button(x, 124, WIDTH, 17, "Set Spawn Where I Am", () -> session.toast(worlds.setSpawn(session.player, info)));
        ui.button(x, 145, WIDTH, 17, "New Photo", () -> session.toast(worlds.newPhoto(info)));
        boolean owner = session.plugin.rules().isOwner(session.player.getUniqueId());
        if (owner) {
            ui.button(x, 166, WIDTH, 17, info.isFriendWorld() ? "Change Creator..." : "Give To A Friend...",
                () -> Pages.askForPlayer(session, "Who gets " + info.title + "?", person -> session.toast(worlds.give(info, person, by))));
        }
        if (!info.isFriendWorld()) return;
        ui.button(x, 294, WIDTH, 17, "Delete World...", Ui.BAD, false, () ->
            Prompt.text(session, "Delete " + info.title + " forever? Type its name.", "World name", "", 24, typed -> {
                if (!typed.equalsIgnoreCase(info.title)) {
                    session.toast(new Outcome(false, "That isn't its name, so nothing was deleted."));
                    return;
                }
                Outcome outcome = worlds.delete(info, by);
                if (session.isClosed()) return; // they were standing in it
                if (outcome.ok()) {
                    session.back();
                    session.back();
                }
                session.toast(outcome);
            }));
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
