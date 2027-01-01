package dev.nolanbetter.servermanagement.menu;

import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Old versions of the game, such as 1.12.2, that get in through ViaVersion but can't show the floating menu. */
final class OldGame {
    /** Minecraft 1.19.4, the first version that can show text in the world. */
    private static final int FIRST_WITH_TEXT = 762;

    private OldGame() {}

    static boolean isPlaying(Player player) {
        Plugin via = Bukkit.getPluginManager().getPlugin("ViaVersion");
        if (via == null || !via.isEnabled()) return false; // without it only the newest version gets in
        try {
            ClassLoader loader = via.getClass().getClassLoader();
            Object api = Class.forName("com.viaversion.viaversion.api.Via", true, loader).getMethod("getAPI").invoke(null);
            int version = (int) Class.forName("com.viaversion.viaversion.api.ViaAPI", true, loader)
                .getMethod("getPlayerVersion", UUID.class).invoke(api, player.getUniqueId());
            return version > 0 && version < FIRST_WITH_TEXT;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }
}
