package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.Feature;
import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.PlayerService.Person;
import dev.nolanbetter.servermanagement.Text;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import dev.nolanbetter.servermanagement.web.WebLogin;

/** Every rule for one player. */
final class PersonPage implements Page {
    private final Person person;

    PersonPage(Person person) {
        this.person = person;
    }

    @Override
    public void draw(Ui ui, MenuSession session) {
        ui.panel(36, 50, 568, 276);
        ui.button(46, 56, 50, 17, "< Back", session::back);
        ui.head(4, 104, 57, 14, person.id(), person.name());
        ui.heading(4, 124, 61, person.name());

        WebLogin web = session.plugin.web();
        if (web != null && web.find(person.name()) != null) {
            ui.button(494, 56, 98, 17, "New Password", () -> {
                Outcome outcome = web.newPassword(person.name(), session.player.getName());
                session.toast(new Outcome(outcome.ok(), outcome.ok() ? "The new password is in your chat." : outcome.message()));
                session.player.sendMessage(outcome.ok() ? Text.good(outcome.message()) : Text.bad(outcome.message()));
            });
        }

        float y = 78;
        for (Feature feature : Feature.values()) {
            ui.rectangle(3, 42, y, 556, 1, Ui.LINE);
            ui.icon(4, 48, y + 6, 16, feature.iconAtlas, feature.iconSprite);
            ui.text(4, 72, y + 6, feature.title, Ui.WHITE);
            boolean can = session.plugin.rules().allowed(person.id(), feature, null);
            ui.text(4, 72, y + 17, 0.75f, Align.LEFT, can ? "Can use this right now" : "Can't use this right now", can ? Ui.WARN : Ui.DIM);
            Pages.accessButtons(ui, session, 420, y + 6, person, feature);
            y += 27;
        }
    }
}
