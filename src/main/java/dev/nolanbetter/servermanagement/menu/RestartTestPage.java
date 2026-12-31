package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.menu.Canvas.Align;

/** Makes sure the host switches the server back on, before trusting it to do that while nobody is around. */
final class RestartTestPage implements Page {
    @Override
    public void draw(Ui ui, MenuSession session) {
        ui.panel(150, 90, 340, 166);
        ui.heading(4, 164, 104, "Try a restart first");
        String[] lines = {
            "The plugin can only switch the server off. Your host",
            "has to switch it on again. Most hosts do, but let's",
            "find out now while you're here.",
            "",
            "If it comes back by itself, Restart When Empty turns on.",
            "If it's still off after 2 minutes, start it yourself.",
        };
        float y = 122;
        for (String line : lines) {
            ui.text(4, 164, y, line, Ui.DIM);
            y += 12;
        }
        int players = session.plugin.players().online().size() - 1;
        ui.text(4, 164, 204, players <= 0 ? "Nobody else is online." : "This kicks " + players + (players == 1 ? " other player." : " other players."),
            players <= 0 ? Ui.GOOD : Ui.WARN);
        ui.button(164, 226, 150, 18, "Restart And Test", Ui.WARN, false, () -> session.plugin.restarter().test(session.player.getName()));
        ui.button(326, 226, 150, 18, "Not Now", session::back);
    }
}
