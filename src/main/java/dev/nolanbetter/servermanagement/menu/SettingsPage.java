package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.Updater;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import dev.nolanbetter.servermanagement.web.WebLogin;
import java.util.List;
import java.util.function.IntConsumer;
import org.bukkit.configuration.file.FileConfiguration;

/** Three columns of settings. Friends only get the middle one, which is about their own menu. */
final class SettingsPage implements Page {
    private static final float WIDTH = 168;
    private static final List<String> COLORS = List.of("white", "green", "red", "yellow", "blue", "pink");

    private final boolean owner;

    SettingsPage(boolean owner) {
        this.owner = owner;
    }

    @Override
    public void draw(Ui ui, MenuSession session) {
        if (!owner) {
            ui.panel(224, 50, 192, 176);
            drawMenu(ui, session, 236);
            return;
        }
        ui.panel(36, 50, 568, 236);
        ui.rectangle(3, 227, 64, 1, 208, Ui.LINE);
        ui.rectangle(3, 412, 64, 1, 208, Ui.LINE);
        drawGeneral(ui, session, 48);
        drawMenu(ui, session, 236);
        drawUpdates(ui, session, 421);
    }

    private static void drawGeneral(Ui ui, MenuSession session, float x) {
        ui.heading(4, x, 64, "General");
        boolean delete = "delete".equals(session.settings().getString("bad-items"));
        ui.button(x, 80, WIDTH, 17, "Hacked Items: " + (delete ? "Delete" : "Clean"), () -> set(session, "bad-items", delete ? "clean" : "delete"));
        toggle(ui, x, 102, "Alerts", session.settings().getBoolean("alerts", true), on -> set(session, "alerts", on));
        ui.text(4, x, 128, 0.75f, Align.LEFT, "Clean turns a hacked item into a", Ui.DIM);
        ui.text(4, x, 137, 0.75f, Align.LEFT, "normal one. Delete removes it.", Ui.DIM);
        ui.text(4, x, 150, 0.75f, Align.LEFT, "Alerts tell you in chat when", Ui.DIM);
        ui.text(4, x, 159, 0.75f, Align.LEFT, "someone tries a blocked thing.", Ui.DIM);
        toggle(ui, x, 176, "Fight Bots Use TNT", session.settings().getBoolean("bots-use-tnt", false), on -> set(session, "bots-use-tnt", on));
        ui.text(4, x, 202, 0.75f, Align.LEFT, "For bots with the Cart kit. Friends", Ui.DIM);
        ui.text(4, x, 211, 0.75f, Align.LEFT, "who can use /fb can use it too.", Ui.DIM);
        ui.button(x, 228, WIDTH, 17, "Home Page News...", () -> Prompt.lines(session, "News on the home page", "Everybody sees this",
            session.plugin.news(), text -> session.plugin.setNews(text, session.player.getName())));
        toggle(ui, x, 250, "Menu Opens On Join", session.settings().getBoolean("menu.open-on-join", true), on -> set(session, "menu.open-on-join", on));
    }

    private static void drawMenu(Ui ui, MenuSession session, float x) {
        MenuPrefs prefs = session.prefs();
        ui.heading(4, x, 64, "Menu");
        toggle(ui, x, 80, "Sounds", prefs.sounds, on -> {
            prefs.sounds = on;
            session.prefsChanged();
        });
        toggle(ui, x, 102, "See-Through Menu", prefs.seeThrough, on -> {
            prefs.seeThrough = on;
            session.prefsChanged();
        });
        String color = prefs.cursorColor;
        ui.button(x, 124, WIDTH, 17, "Cursor Color: " + color.substring(0, 1).toUpperCase() + color.substring(1), () -> {
            prefs.cursorColor = COLORS.get((COLORS.indexOf(color) + 1) % COLORS.size());
            session.prefsChanged();
        });
        slider(ui, session, x, 146, "Sensitivity: ", "", prefs.sensitivity, MenuPrefs.MIN_SENSITIVITY, MenuPrefs.MAX_SENSITIVITY, value -> {
            prefs.sensitivity = value;
            session.prefsChanged();
        });
        slider(ui, session, x, 168, "Menu Size: ", "%", prefs.size, 60, 200, value -> {
            prefs.size = value;
            session.prefsChanged();
        });
        ui.text(4, x, 194, 0.75f, Align.LEFT, "Playing with a high FOV makes the menu", Ui.DIM);
        ui.text(4, x, 203, 0.75f, Align.LEFT, "look small. Raise Menu Size to fix that.", Ui.DIM);
    }

    private static void drawUpdates(Ui ui, MenuSession session, float x) {
        Updater updater = session.plugin.updater();
        FileConfiguration config = session.settings();
        ui.heading(4, x, 64, "Updates");
        toggle(ui, x, 80, "Auto Update", config.getBoolean("updates.auto", true), on -> set(session, "updates.auto", on));
        toggle(ui, x, 102, "Restart When Empty", config.getBoolean("updates.restart-when-empty"), on -> {
            if (on && !session.plugin.restarter().works()) session.open(new RestartTestPage());
            else set(session, "updates.restart-when-empty", on);
        });
        ui.button(x, 124, WIDTH, 17, "Update Now", () -> updater.check(true, message -> {
            if (!session.isClosed()) session.toast(new Outcome(true, message));
        }));
        ui.text(4, x, 150, "Version " + updater.version(), Ui.WHITE);
        String waiting = updater.waitingVersion();
        ui.text(4, x, 162, 0.75f, Align.LEFT, waiting != null ? waiting + " is ready. Restart to finish." : FontWidth.fit(updater.status(), 222),
            waiting != null ? Ui.GOOD : Ui.DIM);
        drawBrowser(ui, session, x);
    }

    private static void drawBrowser(Ui ui, MenuSession session, float x) {
        WebLogin web = session.plugin.web();
        ui.heading(4, x, 184, "Browser Players");
        if (web == null) {
            ui.text(4, x, 200, 0.75f, Align.LEFT, "Needs the EaglerXServer plugin.", Ui.DIM);
            return;
        }
        String by = session.player.getName();
        toggle(ui, x, 200, "Can Join", web.isOn(), on -> {
            web.setOn(on, by);
            session.redraw();
        });
        toggle(ui, x, 222, "Can Make Worlds", web.mayMakeWorlds(), on -> {
            web.setMayMakeWorlds(on, by);
            session.redraw();
        });
        ui.text(4, x, 248, 0.75f, Align.LEFT, "People who play Eaglercraft on a website.", Ui.DIM);
        ui.text(4, x, 257, 0.75f, Align.LEFT, "Their names start with " + web.prefix() + " and they", Ui.DIM);
        ui.text(4, x, 266, 0.75f, Align.LEFT, "need a password instead of an account.", Ui.DIM);
    }

    private interface Toggle {
        void set(boolean on);
    }

    private static void toggle(Ui ui, float x, float y, String label, boolean on, Toggle change) {
        ui.button(x, y, WIDTH, 17, label + ": " + (on ? "ON" : "OFF"), on ? Ui.GOOD : Ui.WHITE, false, () -> change.set(!on));
    }

    /** Click anywhere on it to pick a value, in steps of 5. */
    private static void slider(Ui ui, MenuSession session, float x, float y, String label, String unit, int current, int min, int max, IntConsumer change) {
        int value = Math.clamp(current, min, max);
        float room = WIDTH - 8;
        ui.rectangle(4, x, y, WIDTH, 17, ui.hovering(x, y, WIDTH, 17) ? 0xFFFFFFFF : 0xFF000000);
        ui.rectangle(5, x + 1, y + 1, WIDTH - 2, 15, 0xFF2C2C2C);
        ui.rectangle(6, x + 1 + room * (value - min) / (max - min), y + 1, 6, 15, 0xFFA9A9A9);
        ui.text(8, x + WIDTH / 2, y + 5, 1, Align.CENTER, label + value + unit, Ui.WHITE);
        ui.clickable(x, y, WIDTH, 17, () -> {
            float at = Math.clamp((session.cursorX() - x - 4) / room, 0, 1);
            change.accept(Math.round((min + at * (max - min)) / 5) * 5);
        });
    }

    private static void set(MenuSession session, String key, Object value) {
        session.settings().set(key, value);
        session.plugin.saveConfig();
        session.redraw();
    }
}
