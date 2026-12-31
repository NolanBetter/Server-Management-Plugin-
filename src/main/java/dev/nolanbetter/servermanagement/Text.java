package dev.nolanbetter.servermanagement;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/** The three kinds of chat message the plugin sends. */
public final class Text {
    private Text() {}

    public static Component info(String message) {
        return Component.text(message, NamedTextColor.GRAY);
    }

    public static Component good(String message) {
        return Component.text(message, NamedTextColor.GREEN);
    }

    public static Component bad(String message) {
        return Component.text(message, NamedTextColor.RED);
    }
}
