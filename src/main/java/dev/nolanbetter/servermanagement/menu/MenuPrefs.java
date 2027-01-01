package dev.nolanbetter.servermanagement.menu;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/** How the menu looks and feels for one player. Saved with the player, starting from the values in config.yml. */
final class MenuPrefs {
    /** Any slower and it takes several full turns to get across the menu. */
    static final int MIN_SENSITIVITY = 25, MAX_SENSITIVITY = 150;

    private final PersistentDataContainer data;
    boolean sounds, seeThrough;
    int size, sensitivity;
    String cursorColor;

    MenuPrefs(Player player, ConfigurationSection config, boolean owner) {
        ConfigurationSection defaults = config.getConfigurationSection(owner && config.contains("owner-menu") ? "owner-menu" : "menu");
        if (defaults == null) defaults = config;
        data = player.getPersistentDataContainer();
        sounds = data.getOrDefault(key("sounds"), PersistentDataType.BOOLEAN, defaults.getBoolean("sounds", true));
        seeThrough = data.getOrDefault(key("see_through"), PersistentDataType.BOOLEAN, defaults.getBoolean("see-through", true));
        size = data.getOrDefault(key("size"), PersistentDataType.INTEGER, defaults.getInt("size", 100));
        sensitivity = Math.clamp(data.getOrDefault(key("sensitivity"), PersistentDataType.INTEGER, defaults.getInt("sensitivity", 50)),
            MIN_SENSITIVITY, MAX_SENSITIVITY);
        cursorColor = data.getOrDefault(key("cursor_color"), PersistentDataType.STRING, defaults.getString("cursor-color", "white"));
    }

    void save() {
        data.set(key("sounds"), PersistentDataType.BOOLEAN, sounds);
        data.set(key("see_through"), PersistentDataType.BOOLEAN, seeThrough);
        data.set(key("size"), PersistentDataType.INTEGER, size);
        data.set(key("sensitivity"), PersistentDataType.INTEGER, sensitivity);
        data.set(key("cursor_color"), PersistentDataType.STRING, cursorColor);
    }

    private static NamespacedKey key(String name) {
        return new NamespacedKey("servermanagement", "menu_" + name);
    }
}
