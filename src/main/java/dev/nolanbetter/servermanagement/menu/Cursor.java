package dev.nolanbetter.servermanagement.menu;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;

/** The mouse pointer, built from one thin strip per run of pixels. */
final class Cursor {
    private static final int LAYER = 40;
    private static final float PIXEL = 0.8f;
    /** o is the dark outline, # is the colour. */
    private static final String[] PICTURE = {
        "o",
        "oo",
        "o#o",
        "o##o",
        "o###o",
        "o####o",
        "o#####o",
        "o######o",
        "o###oooo",
        "o#o##o",
        "oo o##o",
        "   o##o",
        "    oo",
    };

    private record Strip(int column, int row, int length, boolean outline) {}

    private final Canvas canvas;
    private final List<Strip> strips = new ArrayList<>();
    private final List<TextDisplay> displays = new ArrayList<>();

    Cursor(Canvas canvas) {
        this.canvas = canvas;
        for (int row = 0; row < PICTURE.length; row++) {
            String line = PICTURE[row];
            int column = 0;
            while (column < line.length()) {
                int end = column;
                while (end < line.length() && line.charAt(end) == line.charAt(column)) end++;
                if (line.charAt(column) != ' ') strips.add(new Strip(column, row, end - column, line.charAt(column) == 'o'));
                column = end;
            }
        }
    }

    void show(float x, float y, String color) {
        int fill = switch (color) {
            case "green" -> 0xFF55FF55;
            case "red" -> 0xFFFF5555;
            case "yellow" -> 0xFFFFFF55;
            case "blue" -> 0xFF55FFFF;
            case "pink" -> 0xFFFF55FF;
            default -> 0xFFFFFFFF;
        };
        for (int i = 0; i < strips.size(); i++) {
            Strip strip = strips.get(i);
            Canvas.Shape shape = canvas.rectangle(LAYER, x + strip.column * PIXEL, y + strip.row * PIXEL,
                strip.length * PIXEL, PIXEL, strip.outline ? 0xFF101010 : fill);
            if (i == displays.size()) {
                displays.add(canvas.spawn(shape));
                continue;
            }
            TextDisplay display = displays.get(i);
            display.setInterpolationDelay(0);
            display.setInterpolationDuration(1);
            Canvas.apply(display, shape);
        }
    }

    void remove() {
        displays.forEach(Entity::remove);
        displays.clear();
    }
}
