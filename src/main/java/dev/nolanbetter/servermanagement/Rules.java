package dev.nolanbetter.servermanagement;

import dev.nolanbetter.servermanagement.menu.ClientView;
import dev.nolanbetter.servermanagement.world.Role;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** Every setting, and the one place that answers "is this player allowed to do this?". */
public final class Rules {

    /** A per-player exception to a rule. */
    public enum Access { DEFAULT, ALLOWED, BLOCKED }

    public record Exceptions(String name, Map<Feature, Access> access) {}

    private final ServerManagement plugin;
    private final File dataFile;

    private final List<String> ownerNames = new ArrayList<>();
    /** Lower-case owner name to the account it was first seen with, so a renamed account can't take over. */
    private final Map<String, UUID> ownerIds = new HashMap<>();
    private final Map<Feature, Boolean> openToEveryone = new EnumMap<>(Feature.class);
    private final Map<Feature, Set<String>> commands = new EnumMap<>(Feature.class);
    private final Map<UUID, Exceptions> exceptions = new LinkedHashMap<>();
    private final Set<UUID> approvedOps = new HashSet<>();
    /** Names of players who were added before they ever joined. */
    private final Map<UUID, String> names = new HashMap<>();
    private boolean opsKnown;
    private boolean protection;

    Rules(ServerManagement plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "data.yml");
    }

    // ---- loading and saving ----

    void load() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();
        if (!config.contains("config-version", true)) {
            // These numbers were made for the first version with worlds. Ones the owner picked himself stay.
            if (config.getInt("worlds.per-player") == 2) config.set("worlds.per-player", 5);
            if (config.getInt("worlds.sleep-after-minutes") == 5) config.set("worlds.sleep-after-minutes", 2);
        }
        if (!config.contains("config-version", true) || config.getInt("config-version") < 3) {
            // Once only the owner had a menu, so these were his. As a start for everybody they can make it far too big.
            for (String key : List.of("sounds", "see-through", "size", "sensitivity", "cursor-color")) {
                config.set("owner-menu." + key, config.get("menu." + key));
                config.set("menu." + key, null);
            }
            config.set("config-version", 3);
        }
        // Adds settings that are new in this version without touching the ones already set.
        config.options().copyDefaults(true);
        plugin.saveConfig();

        protection = config.getBoolean("protection", true);
        ownerNames.clear();
        for (String name : config.getStringList("owners")) {
            if (!name.isBlank()) ownerNames.add(name.trim());
        }
        for (Feature feature : Feature.values()) {
            openToEveryone.put(feature, "everyone".equalsIgnoreCase(config.getString("rules." + feature.id, "owner")));
            Set<String> names = new HashSet<>(feature.commands);
            for (String extra : config.getStringList("extra-commands." + feature.id)) {
                names.add(extra.toLowerCase(Locale.ROOT).replaceFirst("^/", ""));
            }
            commands.put(feature, names);
        }

        YamlConfiguration data = YamlConfiguration.loadConfiguration(dataFile);
        ownerIds.clear();
        readIds(data.getConfigurationSection("owners"), ownerIds);
        ownerIds.keySet().removeIf(name -> ownerNames.stream().noneMatch(owner -> owner.equalsIgnoreCase(name)));
        exceptions.clear();
        ConfigurationSection players = data.getConfigurationSection("players");
        if (players != null) {
            for (String key : players.getKeys(false)) {
                ConfigurationSection section = players.getConfigurationSection(key);
                UUID id = parseId(key);
                if (section == null || id == null) continue;
                Map<Feature, Access> access = new EnumMap<>(Feature.class);
                for (Feature feature : Feature.values()) {
                    String value = section.getString(feature.id);
                    if ("allowed".equals(value)) access.put(feature, Access.ALLOWED);
                    if ("blocked".equals(value)) access.put(feature, Access.BLOCKED);
                }
                if (!access.isEmpty()) exceptions.put(id, new Exceptions(section.getString("name", key), access));
            }
        }
        names.clear();
        ConfigurationSection remembered = data.getConfigurationSection("names");
        if (remembered != null) {
            for (String key : remembered.getKeys(false)) {
                UUID id = parseId(key);
                if (id != null) names.put(id, remembered.getString(key));
            }
        }
        approvedOps.clear();
        opsKnown = data.contains("ops");
        for (String key : data.getStringList("ops")) {
            UUID id = parseId(key);
            if (id != null) approvedOps.add(id);
        }
    }

    private void saveData() {
        YamlConfiguration data = new YamlConfiguration();
        data.options().setHeader(List.of("Saved by ServerManagement. Change this in the menu or with /sm, not here."));
        ownerIds.forEach((name, id) -> data.set("owners." + name, id.toString()));
        exceptions.forEach((id, player) -> {
            data.set("players." + id + ".name", player.name());
            player.access().forEach((feature, access) ->
                data.set("players." + id + "." + feature.id, access.name().toLowerCase(Locale.ROOT)));
        });
        names.forEach((id, name) -> data.set("names." + id, name));
        if (opsKnown) data.set("ops", approvedOps.stream().map(UUID::toString).sorted().toList());
        try {
            data.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save data.yml: " + e.getMessage());
        }
    }

    private static void readIds(@Nullable ConfigurationSection section, Map<String, UUID> into) {
        if (section == null) return;
        for (String name : section.getKeys(false)) {
            UUID id = parseId(section.getString(name, ""));
            if (id != null) into.put(name.toLowerCase(Locale.ROOT), id);
        }
    }

    private static @Nullable UUID parseId(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ---- the actual questions ----

    /**
     * @param player null when nobody knows who is behind it, such as TNT that was already there
     * @param world  where it happens. In a friend's world its creator decides about TNT and mobs.
     *               Null when it could reach any world, so only the server owner's rules count.
     */
    public boolean allowed(@Nullable UUID player, Feature feature, @Nullable World world) {
        if (!protection || isOwner(player)) return true;
        if (feature == Feature.TNT && isBot(player) && plugin.getConfig().getBoolean("bots-use-tnt")) return true;
        WorldInfo info = world == null ? null : plugin.worlds().of(world);
        if (info != null && info.isFriendWorld()) {
            boolean everything = player == null || access(player, feature) != Access.BLOCKED
                && plugin.worlds().role(player, info).includes(Role.EVERYTHING);
            if (feature.friendsDecide) return everything;
            // Hacked items are fine as long as they can't leave that world.
            if ((feature == Feature.OP_ITEMS || feature == Feature.ATTRIBUTES) && player != null && info.ownInventory && everything) return true;
        }
        if (player == null) return openToEveryone.get(feature);
        return switch (access(player, feature)) {
            case ALLOWED -> true;
            case BLOCKED -> false;
            case DEFAULT -> openToEveryone.get(feature);
        };
    }

    public boolean allowed(Player player, Feature feature) {
        return allowed(player.getUniqueId(), feature, player.getWorld());
    }

    /** Fight Bots and other fake players. */
    private static boolean isBot(@Nullable UUID id) {
        Player player = id == null ? null : Bukkit.getPlayer(id);
        return player != null && !ClientView.isRealPlayer(player);
    }

    public boolean isOwner(@Nullable UUID player) {
        return player != null && ownerIds.containsValue(player);
    }

    public Set<String> commands(Feature feature) {
        return commands.get(feature);
    }

    // ---- owners ----

    /** The first owner that has been on the server, or null if none has. */
    public PlayerService.@Nullable Person firstOwner() {
        for (String name : ownerNames) {
            UUID id = ownerIds.get(name.toLowerCase(Locale.ROOT));
            if (id != null) return new PlayerService.Person(id, name);
        }
        return null;
    }

    /** Links an owner name to the account that joined with it. Returns true the first time. */
    boolean linkOwner(Player player) {
        String name = player.getName().toLowerCase(Locale.ROOT);
        if (ownerIds.containsKey(name) || ownerNames.stream().noneMatch(owner -> owner.equalsIgnoreCase(name))) return false;
        ownerIds.put(name, player.getUniqueId());
        saveData();
        return true;
    }

    public List<String> ownerNames() {
        return List.copyOf(ownerNames);
    }

    public Collection<UUID> ownerIds() {
        return List.copyOf(ownerIds.values());
    }

    public boolean addOwner(String name) {
        if (ownerNames.stream().anyMatch(owner -> owner.equalsIgnoreCase(name))) return false;
        ownerNames.add(name);
        saveOwners();
        return true;
    }

    public boolean removeOwner(String name) {
        if (!ownerNames.removeIf(owner -> owner.equalsIgnoreCase(name))) return false;
        ownerIds.remove(name.toLowerCase(Locale.ROOT));
        saveOwners();
        return true;
    }

    private void saveOwners() {
        plugin.getConfig().set("owners", new ArrayList<>(ownerNames));
        plugin.saveConfig();
        saveData();
    }

    /** Who to name in "Only X can use this". */
    public String ownerLabel() {
        return ownerNames.isEmpty() ? "the owner" : ownerNames.getFirst();
    }

    // ---- changing rules ----

    public boolean protection() {
        return protection;
    }

    public void setProtection(boolean on) {
        protection = on;
        plugin.getConfig().set("protection", on);
        plugin.saveConfig();
        plugin.rulesChanged();
    }

    public boolean everyone(Feature feature) {
        return openToEveryone.get(feature);
    }

    public void setEveryone(Feature feature, boolean everyone) {
        openToEveryone.put(feature, everyone);
        plugin.getConfig().set("rules." + feature.id, everyone ? "everyone" : "owner");
        plugin.saveConfig();
        plugin.rulesChanged();
    }

    public Access access(UUID player, Feature feature) {
        Exceptions entry = exceptions.get(player);
        return entry == null ? Access.DEFAULT : entry.access().getOrDefault(feature, Access.DEFAULT);
    }

    public void setAccess(UUID player, String name, Collection<Feature> features, Access access) {
        Map<Feature, Access> changed = new EnumMap<>(Feature.class);
        Exceptions old = exceptions.get(player);
        if (old != null) changed.putAll(old.access());
        for (Feature feature : features) {
            if (access == Access.DEFAULT) changed.remove(feature);
            else changed.put(feature, access);
        }
        if (changed.isEmpty()) exceptions.remove(player);
        else exceptions.put(player, new Exceptions(name, changed));
        saveData();
        plugin.rulesChanged();
    }

    public Map<UUID, Exceptions> exceptions() {
        return Map.copyOf(exceptions);
    }

    public long exceptionCount(Feature feature) {
        return exceptions.values().stream().filter(entry -> entry.access().containsKey(feature)).count();
    }

    void rememberName(UUID id, String name) {
        if (!name.equals(names.put(id, name))) saveData();
    }

    @Nullable String rememberedName(UUID id) {
        return names.get(id);
    }

    // ---- op list ----

    boolean opsKnown() {
        return opsKnown;
    }

    Set<UUID> approvedOps() {
        return approvedOps;
    }

    void approveOps(Set<UUID> ops) {
        if (opsKnown && approvedOps.equals(ops)) return;
        opsKnown = true;
        approvedOps.clear();
        approvedOps.addAll(ops);
        saveData();
    }
}
