package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.Text;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import dev.nolanbetter.servermanagement.world.WorldKind;
import dev.nolanbetter.servermanagement.world.WorldService;
import org.bukkit.Bukkit;

/** Picking what a new world is like. */
final class CreateWorldPage implements Page {
    private static final float WIDTH = 168;

    private final WorldService.Plan plan = new WorldService.Plan();
    private boolean working;

    @Override
    public void draw(Ui ui, MenuSession session) {
        ui.panel(36, 50, 568, 276);
        ui.button(46, 56, 50, 17, "< Back", session::back);
        ui.heading(4, 106, 61, "Make a world");
        ui.rectangle(3, 42, 78, 556, 1, Ui.LINE);
        ui.rectangle(3, 227, 86, 1, 230, Ui.LINE);
        ui.rectangle(3, 412, 86, 1, 230, Ui.LINE);

        WorldInfo settings = plan.settings;
        float x = 48;
        ui.heading(4, x, 87, "World");
        ui.text(4, x, 103, "Name", Ui.DIM);
        field(ui, x, 114, plan.title.isEmpty() ? "Click to type a name" : plan.title, plan.title.isEmpty(),
            () -> Prompt.text(session, "Name your world", "World name", plan.title, 24, text -> plan.title = text));
        ui.text(4, x, 139, "Seed", Ui.DIM);
        field(ui, x, 150, plan.seed.isEmpty() ? "Random" : plan.seed, plan.seed.isEmpty(),
            () -> Prompt.text(session, "Seed (leave empty for a random one)", "Seed", plan.seed, 40, text -> plan.seed = text));
        ui.button(x, 175, WIDTH, 17, "Villages, Temples: " + (plan.structures ? "ON" : "OFF"), plan.structures ? Ui.GOOD : Ui.WHITE, false,
            () -> plan.structures = !plan.structures);

        x = 236;
        ui.heading(4, x, 87, "Type");
        float y = 103;
        for (WorldKind kind : WorldKind.values()) {
            ui.icon(4, x, y + 1, 15, kind.iconAtlas, kind.iconSprite);
            ui.button(x + 20, y, WIDTH - 20, 17, kind.title, Ui.WHITE, plan.kind == kind, () -> plan.kind = kind);
            y += 21;
        }

        x = 421;
        ui.heading(4, x, 87, "Settings");
        ui.button(x, 103, WIDTH, 17, "Game Mode: " + Pages.nice(settings.gameMode), () -> plan.setGameMode(Pages.nextGameMode(settings.gameMode)));
        toggle(ui, x, 124, "Cheats", settings.cheats, () -> plan.setCheats(!settings.cheats));
        toggle(ui, x, 145, "Own Inventory", settings.ownInventory, () -> settings.ownInventory = !settings.ownInventory);
        ui.button(x, 166, WIDTH, 17, "Difficulty: " + Pages.nice(settings.difficulty), () -> settings.difficulty = Pages.next(settings.difficulty));
        if (plan.kind != WorldKind.NETHER && plan.kind != WorldKind.END) {
            toggle(ui, x, 187, "Own Nether And End", settings.portals, () -> settings.portals = !settings.portals);
        }
        ui.button(x, 208, WIDTH, 17, "Join: " + settings.join.title, () -> settings.join = Pages.next(settings.join));
        ui.button(x, 229, WIDTH, 17, "Visitors Can: " + settings.others.title, () -> settings.others = Pages.nextRole(settings.others));

        ui.text(4, x, 253, 0.75f, Align.LEFT, settings.ownInventory ? "Everyone starts with nothing here," : "Items are the same as in the main world.", Ui.DIM);
        ui.text(4, x, 262, 0.75f, Align.LEFT, settings.ownInventory ? "and OP items are allowed." : "OP items only work with Own Inventory on.", Ui.DIM);
        ui.text(4, x, 276, 0.75f, Align.LEFT, "You can change all of this and the game", Ui.DIM);
        ui.text(4, x, 285, 0.75f, Align.LEFT, "rules later, except the type.", Ui.DIM);
        ui.button(x, 296, WIDTH, 19, working ? "Making It..." : "Create World", Ui.GOOD, false, () -> create(session));
    }

    private static void toggle(Ui ui, float x, float y, String label, boolean on, Runnable change) {
        ui.button(x, y, WIDTH, 17, label + ": " + (on ? "ON" : "OFF"), on ? Ui.GOOD : Ui.WHITE, false, change);
    }

    private static void field(Ui ui, float x, float y, String text, boolean empty, Runnable click) {
        ui.rectangle(4, x, y, WIDTH, 17, ui.hovering(x, y, WIDTH, 17) ? 0xFFFFFFFF : 0xFFA0A0A0);
        ui.rectangle(5, x + 1, y + 1, WIDTH - 2, 15, 0xFF000000);
        ui.text(6, x + 6, y + 5, FontWidth.fit(text, WIDTH - 12), empty ? Ui.DIM : Ui.WHITE);
        ui.clickable(x, y, WIDTH, 17, click);
    }

    private void create(MenuSession session) {
        if (working) return;
        WorldService worlds = session.plugin.worlds();
        String problem = worlds.checkTitle(plan.title, null);
        if (problem != null) {
            session.toast(new Outcome(false, problem));
            return;
        }
        working = true;
        session.toast(new Outcome(true, "Making " + plan.title + ". The game may freeze for a moment."));
        // A few ticks later, so that message is on screen before the server gets busy.
        Bukkit.getScheduler().runTaskLater(session.plugin, () -> {
            worlds.create(session.player, plan, outcome -> {
                working = false;
                finish(session, outcome);
            });
        }, 5);
    }

    private void finish(MenuSession session, Outcome outcome) {
        if (session.isClosed()) {
            if (session.player.isOnline()) session.player.sendMessage(outcome.ok() ? Text.good(outcome.message() + " Find it in /menu.") : Text.bad(outcome.message()));
            return;
        }
        WorldInfo made = outcome.ok() ? session.plugin.worlds().byTitle(plan.title.strip()) : null;
        if (made != null && session.isShowing(this)) {
            session.back();
            session.open(new WorldPage(made));
        }
        session.toast(outcome);
    }
}
