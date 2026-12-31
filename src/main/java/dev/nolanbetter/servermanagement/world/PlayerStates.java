package dev.nolanbetter.servermanagement.world;

import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.menu.ClientView;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.jspecify.annotations.Nullable;

/**
 * Makes every world feel like its own server: where each player was, their game mode, potion effects and bed
 * there, and for worlds with their own inventory also everything they had.
 *
 * <p>Three things are kept apart. A <i>place</i> is one world in the list. A <i>server</i> is a friend's world with
 * its Nether and End, or all main worlds together. <i>Things</i> are items, XP, health and hunger, which most
 * worlds share with the main one.
 */
public final class PlayerStates {
    private static final String MAIN = "main";
    /** The place the player's current game mode, effects and bed belong to. Saved with the player, so a crash can't mix them up. */
    private static final NamespacedKey PLACE = new NamespacedKey("servermanagement", "place");
    /** Whose things the player is carrying right now. */
    private static final NamespacedKey THINGS = new NamespacedKey("servermanagement", "things");
    /** When the worlds of those two were made. If a world was reset since then, what they hold is worth nothing anymore. */
    private static final NamespacedKey PLACE_SINCE = new NamespacedKey("servermanagement", "place_since");
    private static final NamespacedKey THINGS_SINCE = new NamespacedKey("servermanagement", "things_since");

    private final ServerManagement plugin;
    private final WorldService worlds;
    private final File folder;
    private final Map<UUID, YamlConfiguration> files = new HashMap<>();
    /** Owners who teleported to somebody in another world, to have a look as a spectator. */
    private final Set<UUID> aboutToVisit = new HashSet<>(), visiting = new HashSet<>();

    PlayerStates(ServerManagement plugin, WorldService worlds) {
        this.plugin = plugin;
        this.worlds = worlds;
        this.folder = new File(plugin.getDataFolder(), "players");
    }

    // ---- moving between worlds ----

    /** The next time this player changes worlds is only a visit: as a spectator, and not remembered. */
    void visitNext(Player player) {
        aboutToVisit.add(player.getUniqueId());
    }

    /**
     * Brings the player in line with the world they are in. Does nothing if they already are, so it can be
     * called after anything that could have changed it.
     *
     * @param left where they were before, if they came from another world just now
     */
    void settle(Player player, @Nullable Location left) {
        if (player.isDead() || !ClientView.isRealPlayer(player)) return;
        UUID id = player.getUniqueId();
        PersistentDataContainer data = player.getPersistentDataContainer();
        WorldInfo here = worlds.of(player.getWorld());
        String place = data.getOrDefault(PLACE, PersistentDataType.STRING, WorldService.mainWorld().getName());
        String oldServer = serverOf(place), newServer = server(here);

        if (!place.equals(here.name)) {
            WorldInfo before = worlds.byName(place);
            if (before != null && left != null && !visiting.contains(id)) remember(player, before, left);
        }
        boolean moved = !oldServer.equals(newServer);
        if (moved) {
            player.closeInventory();
            long since = data.getOrDefault(PLACE_SINCE, PersistentDataType.LONG, since(oldServer));
            if (since == since(oldServer)) saveBody(player, oldServer, since);
            if (!oldServer.equals(MAIN)) resetAttributes(player);
            if (aboutToVisit.remove(id)) visiting.add(id);
            else visiting.remove(id);
        }
        swapThings(player, here);
        if (moved) {
            loadBody(player, here, newServer);
            enter(player, here);
        }
        data.set(PLACE, PersistentDataType.STRING, here.name);
        data.set(PLACE_SINCE, PersistentDataType.LONG, since(newServer));
        if (moved) save(id);
    }

    /** The game mode and flying from last time, or what is normal there. */
    private void enter(Player player, WorldInfo here) {
        if (visiting.contains(player.getUniqueId())) {
            player.setGameMode(GameMode.SPECTATOR);
            return;
        }
        ConfigurationSection last = record(player.getUniqueId(), here);
        boolean known = last != null && !worlds.isMainOverworld(here) && last.contains("game-mode")
            // After the creator changed the game mode of the world, everybody starts with the new one.
            && low(here.gameMode).equals(last.getString("normal-game-mode"));
        player.setGameMode(known ? GameMode.valueOf(last.getString("game-mode", "survival").toUpperCase(Locale.ROOT)) : here.gameMode);
        if (known && last.getBoolean("flying") && player.getAllowFlight()) player.setFlying(true);
        if (here.isFriendWorld()) newRecord(player.getUniqueId(), here).set("time", System.currentTimeMillis());
    }

    /** For going to the main Nether or End from the menu, which doesn't count as another server. */
    void restoreGameMode(Player player, WorldInfo here) {
        if (!player.isDead()) enter(player, here);
    }

    /** Saves where somebody is right now, for when they leave the server or it stops. */
    void rememberNow(Player player) {
        if (!ClientView.isRealPlayer(player) || visiting.contains(player.getUniqueId())) return;
        WorldInfo here = worlds.of(player.getWorld());
        if (worlds.isMainOverworld(here)) return;
        remember(player, here, player.getLocation());
        save(player.getUniqueId());
    }

    boolean isVisiting(Player player) {
        return visiting.contains(player.getUniqueId());
    }

    void forget(Player player) {
        files.remove(player.getUniqueId());
        visiting.remove(player.getUniqueId());
        aboutToVisit.remove(player.getUniqueId());
    }

    private void remember(Player player, WorldInfo place, Location spot) {
        // Everybody always starts at the spawn of the main overworld.
        if (worlds.isMainOverworld(place) || worlds.of(spot.getWorld()) != place) return;
        ConfigurationSection to = newRecord(player.getUniqueId(), place);
        to.set("time", System.currentTimeMillis());
        to.set("game-mode", low(player.getGameMode()));
        to.set("normal-game-mode", low(place.gameMode));
        to.set("flying", player.isFlying());
        if (player.isDead()) {
            to.set("spot", null); // back to the spawn next time
            return;
        }
        to.set("spot.world", spot.getWorld().getName());
        to.set("spot.at", List.of(spot.getX(), spot.getY(), spot.getZ(), (double) spot.getYaw(), (double) spot.getPitch()));
    }

    /** Where this player was the last time, or null to start at the spawn. */
    @Nullable Location lastSpot(Player player, WorldInfo place) {
        if (worlds.isMainOverworld(place)) return null;
        ConfigurationSection last = record(player.getUniqueId(), place);
        if (last == null || !last.contains("spot")) return null;
        List<Double> at = last.getDoubleList("spot.at");
        World world = worlds.openDimension(place, last.getString("spot.world", place.name));
        if (world == null || at.size() != 5) return null;
        return new Location(world, at.get(0), at.get(1), at.get(2), at.get(3).floatValue(), at.get(4).floatValue());
    }

    /** Worlds this player has been in, the latest first. */
    public List<WorldInfo> lastPlayed(UUID player) {
        ConfigurationSection places = file(player).getConfigurationSection("worlds");
        List<WorldInfo> played = new ArrayList<>();
        if (places == null) return played;
        for (String name : places.getKeys(false)) {
            WorldInfo info = worlds.byName(name);
            if (info != null && info.isFriendWorld() && record(player, info) != null) played.add(info);
        }
        played.sort(Comparator.comparingLong(info -> -places.getLong(info.name + ".time")));
        return played;
    }

    // ---- potion effects, bed and attributes ----

    private void saveBody(Player player, String server, long since) {
        ConfigurationSection to = file(player.getUniqueId()).createSection("bodies." + server);
        to.set("since", since);
        to.set("effects", new ArrayList<>(player.getActivePotionEffects()));
        Location bed = player.getRespawnLocation(false);
        if (bed != null && serverOf(worlds.of(bed.getWorld()).name).equals(server)) {
            to.set("bed.world", bed.getWorld().getName());
            to.set("bed.at", List.of(bed.getX(), bed.getY(), bed.getZ(), (double) bed.getYaw(), (double) bed.getPitch()));
        }
    }

    private void loadBody(Player player, WorldInfo here, String server) {
        player.clearActivePotionEffects();
        ConfigurationSection from = file(player.getUniqueId()).getConfigurationSection("bodies." + server);
        Location bed = null;
        if (from != null && from.getLong("since") == since(server)) {
            for (Object effect : from.getList("effects", List.of())) {
                if (effect instanceof PotionEffect potion) player.addPotionEffect(potion);
            }
            List<Double> at = from.getDoubleList("bed.at");
            World world = at.size() == 5 ? worlds.openDimension(here, from.getString("bed.world", "")) : null;
            if (world != null) bed = new Location(world, at.get(0), at.get(1), at.get(2), at.get(3).floatValue(), at.get(4).floatValue());
        }
        player.setRespawnLocation(bed, false);
    }

    /** Undoes /attribute from a friend's world, so nobody comes home three blocks tall. */
    private void resetAttributes(Player player) {
        for (Attribute attribute : Registry.ATTRIBUTE) {
            AttributeInstance instance = player.getAttribute(attribute);
            AttributeInstance normal = EntityType.PLAYER.getDefaultAttributes().getAttribute(attribute);
            if (instance == null || normal == null) continue;
            if (instance.getBaseValue() != normal.getBaseValue()) instance.setBaseValue(normal.getBaseValue());
            try {
                ClientView.removeCommandModifiers(instance);
            } catch (ReflectiveOperationException | RuntimeException e) {
                plugin.getLogger().warning("Could not reset " + attribute.getKey() + ": " + e);
            }
        }
        if (player.getHealth() > maxHealth(player)) player.setHealth(maxHealth(player));
    }

    // ---- items, XP, health and hunger ----

    private void swapThings(Player player, WorldInfo here) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        String carrying = data.getOrDefault(THINGS, PersistentDataType.STRING, MAIN);
        String wanted = here.isFriendWorld() && here.ownInventory ? here.name : MAIN;
        if (carrying.equals(wanted)) return;
        player.closeInventory();
        YamlConfiguration file = file(player.getUniqueId());
        long since = data.getOrDefault(THINGS_SINCE, PersistentDataType.LONG, since(carrying));
        if (since == since(carrying)) saveThings(player, file.createSection("things." + carrying), since);
        loadThings(player, file.getConfigurationSection("things." + wanted), since(wanted));
        data.set(THINGS, PersistentDataType.STRING, wanted);
        data.set(THINGS_SINCE, PersistentDataType.LONG, since(wanted));
        // Both halves of the swap have to be on disk, or a crash could double or lose items.
        save(player.getUniqueId());
        player.saveData();
    }

    private long since(String name) {
        WorldInfo info = worlds.byName(name);
        return name.equals(MAIN) || info == null ? 0 : info.since;
    }

    private static void saveThings(Player player, ConfigurationSection to, long since) {
        to.set("since", since);
        to.set("items", bytes(player.getInventory().getContents()));
        to.set("ender-chest", bytes(player.getEnderChest().getContents()));
        to.set("level", player.getLevel());
        to.set("xp", (double) player.getExp());
        to.set("total-xp", player.getTotalExperience());
        to.set("health", player.getHealth());
        to.set("food", player.getFoodLevel());
        to.set("saturation", (double) player.getSaturation());
        to.set("exhaustion", (double) player.getExhaustion());
    }

    private static void loadThings(Player player, @Nullable ConfigurationSection from, long since) {
        boolean known = from != null && from.getLong("since") == since;
        player.getInventory().clear();
        player.getEnderChest().clear();
        if (known) {
            player.getInventory().setContents(items(from.getString("items", ""), player.getInventory().getSize()));
            player.getEnderChest().setContents(items(from.getString("ender-chest", ""), player.getEnderChest().getSize()));
        }
        player.setLevel(known ? from.getInt("level") : 0);
        player.setExp(known ? Math.clamp((float) from.getDouble("xp"), 0, 1) : 0);
        player.setTotalExperience(known ? from.getInt("total-xp") : 0);
        double health = known ? from.getDouble("health", 20) : maxHealth(player);
        player.setHealth(Math.clamp(health, 1, Math.max(1, maxHealth(player))));
        player.setFoodLevel(known ? from.getInt("food", 20) : 20);
        player.setSaturation(known ? (float) from.getDouble("saturation") : 5);
        player.setExhaustion(known ? (float) from.getDouble("exhaustion") : 0);
        player.setFireTicks(0);
        player.setRemainingAir(player.getMaximumAir());
    }

    private static double maxHealth(Player player) {
        AttributeInstance most = player.getAttribute(Attribute.MAX_HEALTH);
        return most == null ? 20 : most.getValue();
    }

    private static String bytes(@Nullable ItemStack[] items) {
        return Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(items));
    }

    private static ItemStack[] items(String text, int size) {
        ItemStack[] all = new ItemStack[size];
        if (text.isEmpty()) return all;
        ItemStack[] saved = ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(text));
        System.arraycopy(saved, 0, all, 0, Math.min(size, saved.length));
        return all;
    }

    // ---- which worlds belong together ----

    private String server(WorldInfo info) {
        return info.isFriendWorld() ? info.name : MAIN;
    }

    private String serverOf(String place) {
        WorldInfo info = worlds.byName(place);
        // A deleted world was still a server of its own.
        if (info == null) return Bukkit.getWorld(place) == null ? place : MAIN;
        return server(info);
    }

    boolean sameServer(World one, World other) {
        return one.equals(other) || server(worlds.of(one)).equals(server(worlds.of(other)));
    }

    // ---- files ----

    /** What was saved about this player in this world, unless the world was reset since then. */
    private @Nullable ConfigurationSection record(UUID player, WorldInfo place) {
        ConfigurationSection record = file(player).getConfigurationSection("worlds." + place.name);
        return record == null || record.getLong("since") != place.since ? null : record;
    }

    private ConfigurationSection newRecord(UUID player, WorldInfo place) {
        ConfigurationSection record = record(player, place);
        if (record != null) return record;
        record = file(player).createSection("worlds." + place.name);
        record.set("since", place.since);
        return record;
    }

    private YamlConfiguration file(UUID player) {
        YamlConfiguration open = files.get(player);
        if (open != null) return open;
        YamlConfiguration read = YamlConfiguration.loadConfiguration(new File(folder, player + ".yml"));
        if (Bukkit.getPlayer(player) != null) files.put(player, read);
        return read;
    }

    private void save(UUID player) {
        YamlConfiguration file = files.get(player);
        if (file == null) return;
        try {
            // Written next to it first, so a crash halfway never leaves a broken file.
            File target = new File(folder, player + ".yml"), fresh = new File(folder, player + ".yml.new");
            file.save(fresh);
            java.nio.file.Files.move(fresh.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save what " + player + " has in each world: " + e.getMessage());
        }
    }

    static Environment environmentOf(String dimension, WorldInfo info) {
        if (dimension.equals(info.linkedName(Environment.NETHER))) return Environment.NETHER;
        return dimension.equals(info.linkedName(Environment.THE_END)) ? Environment.THE_END : Environment.NORMAL;
    }

    private static String low(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
