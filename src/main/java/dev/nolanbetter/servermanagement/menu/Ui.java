package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import dev.nolanbetter.servermanagement.world.SpawnPhotos;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.object.ObjectContents;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** The building blocks pages are made of: panels, text, buttons, heads. Rebuilt from scratch on every change. */
final class Ui {
    static final TextColor WHITE = NamedTextColor.WHITE;
    static final TextColor DIM = TextColor.color(0xA8A8A8);
    static final TextColor GOOD = TextColor.color(0x6BEA6B);
    static final TextColor BAD = TextColor.color(0xFF6B6B);
    static final TextColor WARN = TextColor.color(0xFFD35C);

    static final int LINE = 0xFF3C3C3C;

    /** A spot on the screen that can be clicked or scrolled. */
    record Region(float x, float y, float width, float height, @Nullable Runnable click, @Nullable ScrollAction scroll) {
        boolean contains(float px, float py) {
            return px >= x && px < x + width && py >= y && py < y + height;
        }
    }

    interface ScrollAction {
        void scroll(int rows);
    }

    private final Canvas canvas;
    private final float cursorX, cursorY;
    private final boolean seeThrough;
    private final List<Region> regions = new ArrayList<>();

    Ui(Canvas canvas, float cursorX, float cursorY, boolean seeThrough) {
        this.canvas = canvas;
        this.cursorX = cursorX;
        this.cursorY = cursorY;
        this.seeThrough = seeThrough;
    }

    List<Region> regions() {
        return regions;
    }

    // ---- plain drawing ----

    void rectangle(int layer, float x, float y, float width, float height, int argb) {
        canvas.draw(canvas.rectangle(layer, x, y, width, height, argb));
    }

    void text(int layer, float x, float y, String text, TextColor color) {
        text(layer, x, y, 1, Align.LEFT, text, color);
    }

    void text(int layer, float x, float y, float scale, Align align, String text, TextColor color) {
        canvas.draw(canvas.text(layer, x, y, scale, align, FontWidth.of(text), Component.text(text, color), true));
    }

    void heading(int layer, float x, float y, String text) {
        // Bold letters are one pixel wider.
        canvas.draw(canvas.text(layer, x, y, 1, Align.LEFT, FontWidth.of(text) + text.length(),
            Component.text(text, WHITE, TextDecoration.BOLD), true));
    }

    /** The dark box with a light edge that pages sit on. */
    void panel(float x, float y, float width, float height) {
        rectangle(1, x, y, width, 1, 0xFF101010);
        rectangle(1, x, y + height - 1, width, 1, 0xFF101010);
        rectangle(1, x, y, 1, height, 0xFF101010);
        rectangle(1, x + width - 1, y, 1, height, 0xFF101010);
        rectangle(2, x + 1, y + 1, width - 2, 2, 0xFFC6C6C6);
        rectangle(2, x + 1, y + 1, 2, height - 2, 0xFFA8A8A8);
        rectangle(2, x + 1, y + height - 3, width - 2, 2, 0xFF6E6E6E);
        rectangle(2, x + width - 3, y + 1, 2, height - 2, 0xFF7E7E7E);
        rectangle(0, x + 1, y + 1, width - 2, height - 2, seeThrough ? 0xE0242424 : 0xFF262626);
    }

    // ---- pictures ----

    void icon(int layer, float x, float y, float size, String atlas, String sprite) {
        picture(layer, x, y, size, Component.object(ObjectContents.sprite(Key.key(atlas), Key.key(sprite))));
    }

    void head(int layer, float x, float y, float size, UUID id, String name) {
        Player online = Bukkit.getPlayer(id);
        ObjectContents head;
        if (online != null) head = ObjectContents.playerHead(online.getPlayerProfile());
        else if (name.matches("\\w{1,16}")) head = ObjectContents.playerHead(name);
        else head = ObjectContents.playerHead(id);
        picture(layer, x, y, size, Component.object(head));
    }

    private void picture(int layer, float x, float y, float size, Component picture) {
        canvas.draw(canvas.text(layer, x, y, size / 8, Align.LEFT, 8, picture, false));
    }

    /** A spawn photo made of square pixels. */
    void photo(int layer, float x, float y, float pixel, SpawnPhotos.Photo photo) {
        for (int row = 0; row < photo.height(); row++) {
            canvas.draw(canvas.pixels(layer, x, y + row * pixel, pixel, photo.pixels(), row * photo.width(), photo.width()));
        }
    }

    // ---- things to click ----

    boolean hovering(float x, float y, float width, float height) {
        return cursorX >= x && cursorX < x + width && cursorY >= y && cursorY < y + height;
    }

    void clickable(float x, float y, float width, float height, Runnable click) {
        regions.add(new Region(x, y, width, height, click, null));
    }

    void scrollable(float x, float y, float width, float height, ScrollAction scroll) {
        regions.add(new Region(x, y, width, height, null, scroll));
    }

    void button(float x, float y, float width, float height, String label, Runnable click) {
        button(x, y, width, height, label, WHITE, false, click);
    }

    /** A stone-grey Minecraft button. A pressed one has a white line under it. */
    void button(float x, float y, float width, float height, String label, TextColor color, boolean pressed, Runnable click) {
        boolean hover = hovering(x, y, width, height);
        rectangle(4, x, y, width, height, hover ? 0xFFFFFFFF : 0xFF1B1B1B);
        rectangle(5, x + 1, y + 1, width - 2, height - 2, pressed ? 0xFF8C8C8C : 0xFFA9A9A9);
        rectangle(6, x + 2, y + 2, width - 3, height - 3, pressed ? 0xFF7D7D7D : hover ? 0xFF7F7F7F : 0xFF6A6A6A);
        if (pressed) rectangle(7, x + 1, y + height - 2, width - 2, 1, 0xFFFFFFFF);
        text(8, x + width / 2, y + height / 2 - 3.5f, 1, Align.CENTER, FontWidth.fit(label, width - 6), color);
        clickable(x, y, width, height, click);
    }

    /** Shows how far down a long list is scrolled. */
    void scrollbar(float x, float y, float height, int first, int visible, int total) {
        if (total <= visible) return;
        rectangle(4, x, y, 3, height, 0xFF151515);
        float bar = Math.max(8, height * visible / total);
        rectangle(5, x, y + (height - bar) * first / (total - visible), 3, bar, 0xFFA9A9A9);
    }
}
