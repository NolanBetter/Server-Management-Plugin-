package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.Feature;
import dev.nolanbetter.servermanagement.Rules;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;

/** Every rule with its on/off switch. */
final class RulesPage implements Page {
    @Override
    public void draw(Ui ui, MenuSession session) {
        Rules rules = session.plugin.rules();
        ui.panel(36, 50, 568, 276);
        ui.heading(4, 48, 61, "Who can use what");
        boolean on = rules.protection();
        ui.button(490, 56, 102, 17, on ? "Protection: ON" : "Protection: OFF", on ? Ui.GOOD : Ui.BAD, false, () -> {
            rules.setProtection(!on);
            Pages.logged(session, "turned protection " + (on ? "off" : "on"));
        });

        float y = 78;
        for (Feature feature : Feature.values()) {
            ui.rectangle(3, 42, y, 556, 1, Ui.LINE);
            ui.icon(4, 48, y + 6, 16, feature.iconAtlas, feature.iconSprite);
            ui.text(4, 72, y + 6, feature.title, on ? Ui.WHITE : Ui.DIM);
            ui.text(4, 72, y + 17, 0.75f, Align.LEFT, feature.description, Ui.DIM);
            Pages.ruleButton(ui, session, 376, y + 5, 108, feature);
            long exceptions = rules.exceptionCount(feature);
            ui.button(490, y + 5, 102, 17, exceptions == 0 ? "Players..." : "Players (" + exceptions + ")...",
                () -> session.open(new FeaturePage(feature)));
            y += 27;
        }
    }
}
