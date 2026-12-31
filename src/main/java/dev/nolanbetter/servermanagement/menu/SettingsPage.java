package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.Updater;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import java.util.List;
import org.bukkit.configuration.file.FileConfiguration;

/** Three columns of settings. */
final class SettingsPage implements Page {
    private static final float WIDTH = 168;
    private static final List<String> COLORS = List.of("white", "green", "red", "yellow", "blue", "pink");

    @Override
    public void draw(Ui ui, MenuSession session) {
        FileConfiguration config = session.settings();
        ui.panel(36, 50, 568, 212);
        ui.rectangle(3, 227, 64, 1, 184, Ui.LINE);
        ui.rectangle(3, 412, 64, 1, 184, Ui.LINE);

        float x = 48;
        ui.heading(4, x, 64, "General");
        boolean delete = "delete".equals(config.getString("bad-items"));
        ui.button(x, 80, WIDTH, 17, "Hacked Items: " + (delete ? "Delete" : "Clean"), () -> set(session, "bad-items", delete ? "clean" : "delete"));
        toggle(ui, session, x, 102, "Alerts", "alerts", true);
        ui.text(4, x, 128, 0.75f, Align.LEFT, "Clean turns a hacked item into a", Ui.DIM);
        ui.text(4, x, 137, 0.75f, Align.LEFT, "normal one. Delete removes it.", Ui.DIM);
        ui.text(4, x, 150, 0.75f, Align.LEFT, "Alerts tell you in chat when", Ui.DIM);
        ui.text(4, x, 159, 0.75f, Align.LEFT, "someone tries a blocked thing.", Ui.DIM);

        x = 236;
        ui.heading(4, x, 64, "Menu");
        toggle(ui, session, x, 80, "Sounds", "menu.sounds", true);
        toggle(ui, session, x, 102, "See-Through Menu", "menu.see-through", true);
        String color = config.getString("menu.cursor-color", "white");
        ui.button(x, 124, WIDTH, 17, "Cursor Color: " + color.substring(0, 1).toUpperCase() + color.substring(1),
            () -> set(session, "menu.cursor-color", next(COLORS, color)));
        slider(ui, session, x, 146, "Sensitivity: ", "", "menu.sensitivity", 50, 10, 150);
        slider(ui, session, x, 168, "Menu Size: ", "%", "menu.size", 100, 60, 200);
        ui.text(4, x, 194, 0.75f, Align.LEFT, "Playing with a high FOV makes the menu", Ui.DIM);
        ui.text(4, x, 203, 0.75f, Align.LEFT, "look small. Raise Menu Size to fix that.", Ui.DIM);

        Updater updater = session.plugin.updater();
        x = 421;
        ui.heading(4, x, 64, "Updates");
        toggle(ui, session, x, 80, "Auto Update", "updates.auto", true);
        boolean restart = config.getBoolean("updates.restart-when-empty");
        ui.button(x, 102, WIDTH, 17, "Restart When Empty: " + (restart ? "ON" : "OFF"), restart ? Ui.GOOD : Ui.WHITE, false, () -> {
            if (!restart && !updater.canRestart()) {
                session.toast(new Outcome(false, "Your server has no restart script, so it would just shut down."));
                return;
            }
            set(session, "updates.restart-when-empty", !restart);
        });
        ui.button(x, 124, WIDTH, 17, "Update Now", () -> updater.check(true, message -> {
            if (!session.isClosed()) session.toast(new Outcome(true, message));
        }));
        ui.text(4, x, 150, "Version " + updater.version(), Ui.WHITE);
        String waiting = updater.waitingVersion();
        ui.text(4, x, 162, 0.75f, Align.LEFT, waiting != null ? waiting + " is ready. Restart to finish." : FontWidth.fit(updater.status(), 222),
            waiting != null ? Ui.GOOD : Ui.DIM);
    }

    private static void toggle(Ui ui, MenuSession session, float x, float y, String label, String key, boolean fallback) {
        boolean on = session.settings().getBoolean(key, fallback);
        ui.button(x, y, WIDTH, 17, label + ": " + (on ? "ON" : "OFF"), on ? Ui.GOOD : Ui.WHITE, false, () -> set(session, key, !on));
    }

    /** Click anywhere on it to pick a value, in steps of 5. */
    private static void slider(Ui ui, MenuSession session, float x, float y, String label, String unit, String key, int fallback, int min, int max) {
        int value = Math.clamp(session.settings().getInt(key, fallback), min, max);
        float room = WIDTH - 8;
        ui.rectangle(4, x, y, WIDTH, 17, ui.hovering(x, y, WIDTH, 17) ? 0xFFFFFFFF : 0xFF000000);
        ui.rectangle(5, x + 1, y + 1, WIDTH - 2, 15, 0xFF2C2C2C);
        ui.rectangle(6, x + 1 + room * (value - min) / (max - min), y + 1, 6, 15, 0xFFA9A9A9);
        ui.text(8, x + WIDTH / 2, y + 5, 1, Align.CENTER, label + value + unit, Ui.WHITE);
        ui.clickable(x, y, WIDTH, 17, () -> {
            float at = Math.clamp((session.cursorX() - x - 4) / room, 0, 1);
            set(session, key, Math.round((min + at * (max - min)) / 5) * 5);
        });
    }

    private static void set(MenuSession session, String key, Object value) {
        session.settings().set(key, value);
        session.settingsChanged();
    }

    private static <T> T next(List<T> options, T current) {
        return options.get((options.indexOf(current) + 1) % options.size());
    }
}
