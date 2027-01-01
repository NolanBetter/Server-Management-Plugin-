package dev.nolanbetter.servermanagement;

import com.destroystokyo.paper.event.server.WhitelistToggleEvent;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

/** While the whitelist is on, nobody gets in from Bedrock or the browser, whether they are on the whitelist or not. */
public final class WhitelistGuard implements Listener {
    public static final String JAVA_ONLY = "Only whitelisted Java players can join right now.";

    private final ServerManagement plugin;

    WhitelistGuard(ServerManagement plugin) {
        this.plugin = plugin;
    }

    /** What the owner picked. It only does something while the whitelist is on. */
    public boolean isJavaOnly() {
        return plugin.getConfig().getBoolean("whitelist.java-only", true);
    }

    public void setJavaOnly(boolean on, String by) {
        plugin.getConfig().set("whitelist.java-only", on);
        plugin.saveConfig();
        plugin.activity().add(by, (on ? "kept" : "let") + " Bedrock and browser players " + (on ? "out" : "in") + " while the whitelist is on", false);
        if (Bukkit.hasWhitelist()) sendAway();
    }

    public boolean isClosed() {
        return isJavaOnly() && Bukkit.hasWhitelist();
    }

    /** Browser players with a wrong name or password are stopped before this, and hear the same there. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    void onLogin(AsyncPlayerPreLoginEvent event) {
        UUID id = event.getUniqueId();
        if (isClosed() && !plugin.rules().isOwner(id) && plugin.bedrock() != null && plugin.bedrock().isAccount(id)) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_WHITELIST, Component.text(JAVA_ONLY));
        }
    }

    /** Also when it is turned on with the normal /whitelist command. */
    @EventHandler
    void onToggle(WhitelistToggleEvent event) {
        if (event.isEnabled()) Bukkit.getScheduler().runTask(plugin, this::sendAway);
    }

    private void sendAway() {
        if (!isClosed()) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if ((plugin.isBedrock(player) || plugin.isBrowser(player)) && !plugin.rules().isOwner(player.getUniqueId())) player.kick(Component.text(JAVA_ONLY));
        }
    }
}
