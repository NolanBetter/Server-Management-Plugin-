package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import java.util.function.IntConsumer;

/** Buttons that change a setting. They are as wide as a column of the settings page. */
final class Controls {
    static final float WIDTH = 168;

    interface Toggle {
        void set(boolean on);
    }

    private Controls() {}

    static void toggle(Ui ui, float x, float y, String label, boolean on, Toggle change) {
        ui.button(x, y, WIDTH, 17, label + ": " + (on ? "ON" : "OFF"), on ? Ui.GOOD : Ui.WHITE, false, () -> change.set(!on));
    }

    /** Click anywhere on it to pick a value. */
    static void slider(Ui ui, MenuSession session, float x, float y, String label, int current, int min, int max, int step, IntConsumer change) {
        int value = Math.clamp(current, min, max);
        float room = WIDTH - 8;
        ui.rectangle(4, x, y, WIDTH, 17, ui.hovering(x, y, WIDTH, 17) ? 0xFFFFFFFF : 0xFF000000);
        ui.rectangle(5, x + 1, y + 1, WIDTH - 2, 15, 0xFF2C2C2C);
        ui.rectangle(6, x + 1 + room * (value - min) / (max - min), y + 1, 6, 15, 0xFFA9A9A9);
        ui.text(8, x + WIDTH / 2, y + 5, 1, Align.CENTER, label, Ui.WHITE);
        ui.clickable(x, y, WIDTH, 17, () -> {
            float at = Math.clamp((session.cursorX() - x - 4) / room, 0, 1);
            change.accept(Math.round((min + at * (max - min)) / step) * step);
        });
    }
}
