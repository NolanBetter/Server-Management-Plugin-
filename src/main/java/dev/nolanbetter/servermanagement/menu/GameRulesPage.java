package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import dev.nolanbetter.servermanagement.world.GameRuleList;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import dev.nolanbetter.servermanagement.world.WorldService;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.GameRule;

/** Every game rule of one world, two in a row. */
final class GameRulesPage implements Page {
    private static final float WIDTH = 270;

    private record Pair(GameRule<?> left, @org.jspecify.annotations.Nullable GameRule<?> right) {}

    private final WorldInfo info;
    private final List<Pair> rows = new ArrayList<>();
    private final ScrollList list = new ScrollList();

    GameRulesPage(WorldInfo info) {
        this.info = info;
        List<GameRule<?>> rules = GameRuleList.all();
        for (int i = 0; i < rules.size(); i += 2) rows.add(new Pair(rules.get(i), i + 1 < rules.size() ? rules.get(i + 1) : null));
    }

    @Override
    public void draw(Ui ui, MenuSession session) {
        if (!session.plugin.worlds().mayManage(session.player, info)) {
            session.back();
            return;
        }
        ui.panel(36, 50, 568, 276);
        ui.button(46, 56, 50, 17, "< Back", session::back);
        ui.heading(4, 106, 61, FontWidth.fit(info.title + ": game rules", 300));
        ui.text(4, 592, 61, 1, Align.RIGHT, "Scroll for more", Ui.DIM);
        ui.rectangle(3, 42, 78, 556, 1, Ui.LINE);
        list.draw(ui, 42, 84, 556, 21, 11, rows, (row, y) -> {
            rule(ui, session, 48, y, row.left());
            if (row.right() != null) rule(ui, session, 48 + WIDTH, y, row.right());
        });
    }

    private void rule(Ui ui, MenuSession session, float x, float y, GameRule<?> rule) {
        WorldService worlds = session.plugin.worlds();
        String value = worlds.rule(info, rule);
        ui.text(4, x, y + 6, 0.9f, Align.LEFT, FontWidth.fit(GameRuleList.title(rule), 214), Ui.WHITE);
        if (GameRuleList.isSwitch(rule)) {
            boolean on = Boolean.parseBoolean(value);
            ui.button(x + 202, y + 1, 56, 17, on ? "ON" : "OFF", on ? Ui.GOOD : Ui.DIM, false, () -> worlds.setRule(info, rule, String.valueOf(!on)));
        } else {
            ui.button(x + 202, y + 1, 56, 17, value, () -> Prompt.text(session, GameRuleList.title(rule), "Number", value, 11, typed -> {
                int most = info.isFriendWorld() ? GameRuleList.highest(rule) : Integer.MAX_VALUE;
                String problem = !typed.matches("-?\\d{1,9}") ? "That isn't a whole number."
                    : Integer.parseInt(typed) > most ? "The highest that can go is " + most + "." : null;
                if (problem == null && !worlds.setRule(info, rule, typed)) problem = "The game doesn't accept " + typed + " here.";
                if (problem != null) session.toast(new Outcome(false, problem));
            }));
        }
    }
}
