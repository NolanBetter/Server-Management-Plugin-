package dev.nolanbetter.servermanagement.menu;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A flat 640x360 screen floating right in front of the camera. Everything on it is a text display:
 * plain colours are a stretched space with a background. Only the owner is sent these entities.
 */
final class Canvas {
    static final float WIDTH = 640, HEIGHT = 360;

    /** How far the screen is from the camera. Close, so walls never get in between. */
    private static final float DISTANCE = 0.35f;
    /** Gap between layers. Small enough to look flat, big enough not to flicker. */
    private static final float LAYER = 0.0002f;
    /** Half the height the player sees one block away with the default field of view of 70. */
    private static final float VIEW = 0.7002f;

    enum Align { LEFT, CENTER, RIGHT }

    /** One text display's worth of picture. */
    record Shape(Component text, int background, boolean shadow, float x, float y, float z, float scaleX, float scaleY) {}

    private static final Component BLANK = Component.text(" ");
    private static final Shape HIDDEN = new Shape(Component.empty(), 0, false, 0, 0, 0, 0, 0);

    private final Plugin plugin;
    private final Player viewer;
    private final Location origin;
    private final List<TextDisplay> displays = new ArrayList<>();
    private final List<Shape> shown = new ArrayList<>();
    private List<Shape> drawing = new ArrayList<>();
    private float pixel;

    Canvas(Plugin plugin, Player viewer, Location camera, int sizePercent) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.origin = camera.clone();
        origin.setYaw(camera.getYaw() + 180); // facing back at the camera
        origin.setPitch(0);
        resize(sizePercent);
    }

    void resize(int sizePercent) {
        pixel = 2 * VIEW * DISTANCE / HEIGHT * sizePercent / 100f;
    }

    // ---- making shapes ----

    Shape rectangle(int layer, float x, float y, float width, float height, int argb) {
        float near = depthScale(layer);
        float w = width * pixel * near, h = height * pixel * near;
        // The background of a single space is 5 by 10 font pixels, half a font pixel right of centre.
        return new Shape(BLANK, argb, false, worldX(x) * near + 0.4f * w, worldY(y + height) * near, -DISTANCE + layer * LAYER, 8 * w, 4 * h);
    }

    /** x is the left edge, middle or right edge of the text depending on align, y is the top of the capital letters. */
    Shape text(int layer, float x, float y, float scale, Align align, int fontWidth, Component text, boolean shadow) {
        float near = depthScale(layer);
        // Minecraft centres the line, counting the gap after the last letter.
        float centre = switch (align) {
            case LEFT -> x + (fontWidth / 2f - 1) * scale;
            case CENTER -> x - 0.5f * scale;
            case RIGHT -> x - (fontWidth / 2f) * scale;
        };
        float size = scale * pixel * near / 0.025f;
        return new Shape(text, 0, shadow, worldX(centre) * near, worldY(y + 9 * scale) * near, -DISTANCE + layer * LAYER, size, size);
    }

    /**
     * A row of coloured pixels. Each one is an underlined space, because underlines are the one thing
     * in Minecraft text that joins up without gaps.
     */
    Shape pixels(int layer, float x, float y, float size, int[] colors, int from, int count) {
        float near = depthScale(layer);
        TextComponent.Builder row = Component.text();
        for (int i = 0; i < count; ) {
            int end = i;
            while (end < count && colors[from + end] == colors[from + i]) end++;
            row.append(Component.text(" ".repeat(end - i), TextColor.color(colors[from + i]), TextDecoration.UNDERLINED));
            i = end;
        }
        float unit = size * pixel * near / 0.025f;
        // A space is 4 font pixels wide and an underline 1 high. A little extra height hides the seams between rows.
        return new Shape(row.build(), 0, false, worldX(x + count * size / 2 - size / 8) * near, worldY(y + size) * near,
            -DISTANCE + layer * LAYER, unit / 4, unit * 1.06f);
    }

    private float worldX(float x) {
        return (x - WIDTH / 2) * pixel;
    }

    private float worldY(float y) {
        return (HEIGHT / 2 - y) * pixel;
    }

    /** Closer layers are shrunk a little so everything lines up exactly from the camera. */
    private static float depthScale(int layer) {
        return (DISTANCE - layer * LAYER) / DISTANCE;
    }

    // ---- drawing ----

    void draw(Shape shape) {
        drawing.add(shape);
    }

    /** Shows everything drawn since the last call, and only sends what changed. */
    void show() {
        for (int i = 0; i < Math.max(drawing.size(), displays.size()); i++) {
            Shape shape = i < drawing.size() ? drawing.get(i) : HIDDEN;
            if (i == displays.size()) {
                displays.add(spawn(shape));
                shown.add(shape);
            } else if (!shape.equals(shown.get(i))) {
                apply(displays.get(i), shape);
                shown.set(i, shape);
            }
        }
        drawing = new ArrayList<>();
    }

    TextDisplay spawn(Shape shape) {
        TextDisplay display = origin.getWorld().spawn(origin, TextDisplay.class, entity -> {
            entity.setPersistent(false);
            entity.setVisibleByDefault(false);
            entity.setBillboard(Display.Billboard.FIXED);
            entity.setBrightness(new Display.Brightness(15, 15));
            entity.setLineWidth(10_000);
            entity.setDefaultBackground(false);
            apply(entity, shape);
        });
        viewer.showEntity(plugin, display);
        return display;
    }

    static void apply(TextDisplay display, Shape shape) {
        display.text(shape.text);
        display.setBackgroundColor(Color.fromARGB(shape.background));
        display.setShadowed(shape.shadow);
        display.setTransformation(new Transformation(
            new Vector3f(shape.x, shape.y, shape.z), new Quaternionf(),
            new Vector3f(shape.scaleX, shape.scaleY, 1), new Quaternionf()));
    }

    void remove() {
        displays.forEach(Entity::remove);
        displays.clear();
        shown.clear();
    }
}
