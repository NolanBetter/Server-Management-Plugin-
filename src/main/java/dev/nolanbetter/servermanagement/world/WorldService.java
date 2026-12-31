package dev.nolanbetter.servermanagement.world;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.PlayerService.Person;
import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.Text;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.World.Environment;
import org.bukkit.WorldBorder;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jspecify.annotations.Nullable;

/** The list of worlds: making them, going there, and who may do what in them. */
public final class WorldService {
    /** So nobody can keep making and deleting worlds, which freezes the server for a moment each time. */
    private static final long CREATE_COOLDOWN = 2 * 60_000;

    /** What a friend picked on the create page. */
    public static final class Plan {
        public String title = "";
        public String seed = "";
        public WorldKind kind = WorldKind.NORMAL;
        public boolean structures = true;
        /** Holds the settings the new world starts with. */
        public final WorldInfo settings = new WorldInfo("", "");
    }

    private final ServerManagement plugin;
    private final File file;
    private final Map<String, WorldInfo> worlds = new LinkedHashMap<>();
    private final Map<UUID, Long> lastCreated = new HashMap<>();
    private final Map<String, Integer> emptyMinutes = new HashMap<>();
    private final SpawnPhotos photos;
    private @Nullable Multiverse multiverse;

    public WorldService(ServerManagement plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "worlds.yml");
        this.photos = new SpawnPhotos(plugin);
    }

    public void start() {
        YamlConfiguration data = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection saved = data.getConfigurationSection("worlds");
        if (saved != null) {
            for (String name : saved.getKeys(false)) {
                ConfigurationSection section = saved.getConfigurationSection(name);
                if (section != null) worlds.put(name, WorldInfo.load(name, section));
            }
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Multiverse-Core")) {
            try {
                multiverse = new Multiverse();
            } catch (LinkageError | RuntimeException e) {
                plugin.getLogger().warning("This version of Multiverse-Core doesn't work with /worlds: " + e);
            }
        }
        plugin.getServer().getPluginManager().registerEvents(new WorldListener(plugin, this), plugin);
        plugin.getServer().getPluginManager().registerEvents(new VisitorGuard(this), plugin);
        plugin.getServer().getPluginManager().registerEvents(new WorldPortals(plugin, this), plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::unloadEmpty, 20 * 60, 20 * 60);
    }

    /** False when Multiverse-Core is missing. */
    public boolean available() {
        return multiverse != null;
    }

    public SpawnPhotos photos() {
        return photos;
    }

    // ---- the list ----

    /** Every world a player can see: overworld, Nether, End, other server worlds, then friends' worlds with their own first. */
    public List<WorldInfo> list(@Nullable Player viewer) {
        List<WorldInfo> list = all();
        list.sort(Comparator.<WorldInfo>comparingInt(info -> rank(info, viewer))
            .thenComparing(info -> info.title, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    public List<WorldInfo> all() {
        List<WorldInfo> list = new ArrayList<>();
        if (multiverse == null) return list;
        for (String name : multiverse.names()) {
            if (parentOf(name) == null) list.add(info(name));
        }
        return list;
    }

    private int rank(WorldInfo info, @Nullable Player viewer) {
        World world = Bukkit.getWorld(info.name);
        if (world != null && isMain(world)) {
            return switch (world.getEnvironment()) {
                case NETHER -> 1;
                case THE_END -> 2;
                default -> 0;
            };
        }
        if (!info.isFriendWorld()) return 3;
        return viewer != null && info.creator.id().equals(viewer.getUniqueId()) ? 4 : 5;
    }

    /** The world new players start in, or its Nether and End. */
    static boolean isMain(World world) {
        NamespacedKey key = world.getKey();
        return world.equals(mainWorld()) || key.equals(NamespacedKey.minecraft("the_nether")) || key.equals(NamespacedKey.minecraft("the_end"));
    }

    static World mainWorld() {
        return Bukkit.getWorlds().getFirst();
    }

    private WorldInfo info(String name) {
        return worlds.computeIfAbsent(name, key -> {
            World world = Bukkit.getWorld(key);
            String title = key;
            if (world != null && isMain(world)) {
                title = switch (world.getEnvironment()) {
                    case NETHER -> "Nether";
                    case THE_END -> "The End";
                    default -> "Overworld";
                };
            }
            return new WorldInfo(key, title);
        });
    }

    /** The settings that count in this world. The Nether and End of a friend's world use that world's settings. */
    public WorldInfo of(World world) {
        WorldInfo parent = parentOf(world.getName());
        return parent != null ? parent : info(world.getName());
    }

    /** The friend's world this Nether or End belongs to, or null. */
    private @Nullable WorldInfo parentOf(String name) {
        for (String ending : List.of("_nether", "_the_end")) {
            if (!name.endsWith(ending)) continue;
            WorldInfo parent = worlds.get(name.substring(0, name.length() - ending.length()));
            if (parent != null && parent.isFriendWorld()) return parent;
        }
        return null;
    }

    public List<WorldInfo> madeBy(UUID player) {
        if (multiverse == null) return List.of();
        return worlds.values().stream()
            .filter(info -> info.isFriendWorld() && info.creator.id().equals(player) && multiverse.exists(info.name)).toList();
    }

    public @Nullable WorldInfo byTitle(String title) {
        if (multiverse == null) return null;
        for (String name : multiverse.names()) {
            if (parentOf(name) == null && (info(name).title.equalsIgnoreCase(title) || name.equalsIgnoreCase(title))) return info(name);
        }
        return null;
    }

    /** Real players who are there right now, also in its Nether and End. */
    public List<Player> playersIn(WorldInfo info) {
        List<Player> there = new ArrayList<>();
        for (Person person : plugin.players().online()) {
            Player player = Bukkit.getPlayer(person.id());
            if (player != null && of(player.getWorld()) == info) there.add(player);
        }
        return there;
    }

    // ---- who may do what ----

    public boolean mayManage(Player player, WorldInfo info) {
        return plugin.rules().isOwner(player.getUniqueId())
            || info.isFriendWorld() && info.creator.id().equals(player.getUniqueId());
    }

    public Role role(UUID player, WorldInfo info) {
        if (!info.isFriendWorld() || info.creator.id().equals(player) || plugin.rules().isOwner(player)) return Role.EVERYTHING;
        WorldInfo.Member member = info.members.get(player);
        return member != null ? member.role() : info.others;
    }

    public boolean mayJoin(Player player, WorldInfo info) {
        if (mayManage(player, info)) return true;
        World world = Bukkit.getWorld(info.name);
        if (world != null && world.equals(mainWorld())) return true; // there always has to be somewhere to go
        Role role = role(player.getUniqueId(), info);
        return role != Role.BANNED && switch (info.join) {
            case EVERYONE -> true;
            case INVITED -> info.members.containsKey(player.getUniqueId());
            case NOBODY -> false;
        };
    }

    // ---- going there ----

    public void join(Player player, WorldInfo info, Consumer<Outcome> then) {
        if (!mayJoin(player, info)) {
            then.accept(new Outcome(false, info.title + " isn't open for you."));
            return;
        }
        World world;
        try {
            world = open(info);
        } catch (Multiverse.Failed e) {
            then.accept(failed(info.title + " couldn't be opened", e));
            return;
        }
        arrival(multiverse.spawn(world)).thenCompose(player::teleportAsync).thenAccept(arrived -> then.accept(arrived
            ? new Outcome(true, "Welcome to " + info.title + ".") : new Outcome(false, "You couldn't be sent to " + info.title + ".")));
    }

    /** A safe place next to this one, loading the area first without holding up the server. */
    private static CompletableFuture<Location> arrival(Location wanted) {
        List<CompletableFuture<?>> chunks = new ArrayList<>();
        int chunkX = wanted.getBlockX() >> 4, chunkZ = wanted.getBlockZ() >> 4;
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) chunks.add(wanted.getWorld().getChunkAtAsync(chunkX + x, chunkZ + z));
        }
        return CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new)).thenApply(done -> SafeSpot.near(wanted));
    }

    /** Loads the world if nobody has been there for a while, and gives it its settings. */
    World open(WorldInfo info) throws Multiverse.Failed {
        World world = Bukkit.getWorld(info.name);
        if (world == null) {
            world = multiverse.load(info.name);
            applySettings(info);
        }
        return world;
    }

    public void sendHome(Player player, String why) {
        arrival(multiverse == null ? mainWorld().getSpawnLocation() : multiverse.spawn(mainWorld())).thenCompose(player::teleportAsync);
        player.sendMessage(Text.info(why));
    }

    /** Sends away everyone who isn't allowed in anymore. Call after changing who may join. */
    public void checkVisitors(WorldInfo info) {
        for (Player player : playersIn(info)) {
            if (!mayJoin(player, info)) sendHome(player, info.title + " isn't open for you anymore.");
        }
    }

    // ---- making and deleting ----

    public int limit() {
        return Math.clamp(plugin.getConfig().getInt("worlds.per-player", 2), 0, 20);
    }

    public boolean creatingAllowed() {
        return plugin.getConfig().getBoolean("worlds.friends-can-create", true);
    }

    /** Why this player can't make a world right now, or null if they can. */
    public @Nullable String whyNoNewWorld(Player player) {
        if (plugin.rules().isOwner(player.getUniqueId())) return null;
        if (!creatingAllowed()) return "Making worlds is turned off right now.";
        int made = madeBy(player.getUniqueId()).size();
        if (made >= limit()) return "You already have " + made + " of " + limit() + (limit() == 1 ? " world." : " worlds.");
        long wait = CREATE_COOLDOWN - (System.currentTimeMillis() - lastCreated.getOrDefault(player.getUniqueId(), 0L));
        return wait > 0 ? "Wait " + (wait / 1000 + 1) + " more seconds before making another world." : null;
    }

    /** What is wrong with a world name, or null if it is fine. */
    public @Nullable String checkTitle(String title, @Nullable WorldInfo renaming) {
        if (title.isBlank()) return "Give your world a name first.";
        if (!title.matches("[A-Za-z0-9 _'!&.-]{2,24}")) return "Use 2 to 24 letters, numbers and spaces.";
        WorldInfo same = byTitle(title.strip());
        return same != null && same != renaming ? "There is already a world called " + same.title + "." : null;
    }

    /** Makes the world and finds a nice spawn. The answer comes when it is ready to join. */
    public void create(Player player, Plan plan, Consumer<Outcome> then) {
        String problem = whyNoNewWorld(player);
        if (problem == null) problem = checkTitle(plan.title, null);
        if (problem != null) {
            then.accept(new Outcome(false, problem));
            return;
        }
        String title = plan.title.strip();
        WorldInfo info = WorldInfo.copy(folderName(player.getName(), title), title, plan.settings);
        info.kind = plan.kind.title;
        info.creator = new Person(player.getUniqueId(), player.getName());
        info.created = System.currentTimeMillis();
        if (plan.kind.environment != Environment.NORMAL) info.portals = false;
        lastCreated.put(player.getUniqueId(), System.currentTimeMillis());
        World world;
        try {
            world = Multiverse.generate(info.name, plan.kind, plan.seed, plan.structures);
        } catch (Multiverse.Failed e) {
            then.accept(failed("Your world couldn't be made", e));
            return;
        }
        worlds.put(info.name, info);
        firstSpawn(world, plan.kind).thenAccept(spawn -> {
            world.setSpawnLocation(spawn);
            try {
                multiverse.adopt(world, plan.kind);
            } catch (Multiverse.Failed e) {
                worlds.remove(info.name);
                then.accept(failed("Your world couldn't be made", e));
                return;
            }
            multiverse.setSpawn(world, spawn);
            save();
            applySettings(info);
            plugin.activity().add(player.getName(), "made the world " + title, false);
            photos.take(info, spawn);
            then.accept(new Outcome(true, title + " is ready."));
        });
    }

    private static CompletableFuture<Location> firstSpawn(World world, WorldKind kind) {
        if (kind == WorldKind.VOID) {
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) world.getBlockAt(x, 64, z).setType(Material.STONE);
            }
            return CompletableFuture.completedFuture(new Location(world, 0.5, 65, 0.5));
        }
        return arrival(switch (kind) {
            case NETHER, FLAT -> new Location(world, 0.5, 65, 0.5);
            case END -> new Location(world, 48.5, 65, 0.5, 90, 0); // on the main island, looking at the middle
            default -> findLand(world);
        });
    }

    /** The closest place to the middle that isn't water. Only looks at biomes, so no chunks have to be made. */
    private static Location findLand(World world) {
        for (int ring = 0; ring <= 60; ring++) {
            for (int x = -ring; x <= ring; x++) {
                for (int z = -ring; z <= ring; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != ring) continue;
                    String biome = world.getComputedBiome(x * 48, 64, z * 48).getKey().getKey();
                    if (biome.contains("ocean") || biome.contains("river") || biome.contains("beach")) continue;
                    return new Location(world, x * 48 + 0.5, 65, z * 48 + 0.5);
                }
            }
        }
        return new Location(world, 0.5, 65, 0.5);
    }

    /** Folder and Multiverse name, such as "nolan_sky_castle". */
    private String folderName(String player, String title) {
        String base = (player + "_" + title).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        String name = base;
        for (int i = 2; multiverse.exists(name) || new File(Bukkit.getWorldContainer(), name).exists(); i++) name = base + "_" + i;
        return name;
    }

    public Outcome delete(WorldInfo info, String by) {
        if (!info.isFriendWorld()) return new Outcome(false, "Only friends' worlds can be deleted here.");
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (of(player.getWorld()) == info) player.teleport(SafeSpot.near(multiverse.spawn(mainWorld())));
        }
        try {
            for (Environment environment : List.of(Environment.NETHER, Environment.THE_END, Environment.NORMAL)) {
                multiverse.delete(info.linkedName(environment));
            }
        } catch (Multiverse.Failed e) {
            return failed(info.title + " couldn't be deleted", e);
        }
        worlds.remove(info.name);
        photos.forget(info);
        save();
        plugin.activity().add(by, "deleted the world " + info.title, false);
        return new Outcome(true, info.title + " is deleted.");
    }

    private Outcome failed(String what, Multiverse.Failed error) {
        plugin.getLogger().warning(what + ": " + error.getMessage());
        return new Outcome(false, what + ". The console says why.");
    }

    // ---- settings ----

    /** Hands a world to a friend, who can then manage it. Also for worlds from before this plugin. */
    public Outcome give(WorldInfo info, Person to, String by) {
        World world = Bukkit.getWorld(info.name);
        if (world != null && isMain(world)) return new Outcome(false, info.title + " always stays yours.");
        if (!info.isFriendWorld() && world != null) {
            // Start from how the world is now, so nothing changes just by giving it away.
            info.kind = info.kind.isEmpty() ? "Normal" : info.kind;
            info.difficulty = world.getDifficulty();
            info.pvp = Boolean.TRUE.equals(world.getGameRuleValue(GameRules.PVP));
            info.keepInventory = Boolean.TRUE.equals(world.getGameRuleValue(GameRules.KEEP_INVENTORY));
            info.mobs = Boolean.TRUE.equals(world.getGameRuleValue(GameRules.SPAWN_MOBS));
            info.weather = Boolean.TRUE.equals(world.getGameRuleValue(GameRules.ADVANCE_WEATHER));
            info.gameMode = multiverse.gameMode(world);
            info.others = Role.BUILD;
        }
        info.creator = to;
        info.members.remove(to.id());
        changed(info);
        plugin.activity().add(by, "gave the world " + info.title + " to " + to.name(), false);
        return new Outcome(true, info.title + " belongs to " + to.name() + " now.");
    }

    /** Saves changed settings and uses them right away if the world is awake. */
    public void changed(WorldInfo info) {
        save();
        applySettings(info);
        plugin.rulesChanged();
    }

    private void applySettings(WorldInfo info) {
        if (!info.isFriendWorld() || multiverse == null) return;
        for (Environment environment : List.of(Environment.NORMAL, Environment.NETHER, Environment.THE_END)) {
            String name = info.linkedName(environment);
            multiverse.apply(name, info);
            World world = Bukkit.getWorld(name);
            if (world != null) applySettings(info, world);
        }
        multiverse.save();
    }

    private void applySettings(WorldInfo info, World world) {
        world.setDifficulty(info.difficulty);
        world.setGameRule(GameRules.PVP, info.pvp);
        world.setGameRule(GameRules.KEEP_INVENTORY, info.keepInventory);
        world.setGameRule(GameRules.SPAWN_MOBS, info.mobs);
        world.setGameRule(GameRules.ADVANCE_TIME, info.sky == WorldInfo.Sky.NORMAL);
        // The Nether and the End have no time of day.
        if (info.sky != WorldInfo.Sky.NORMAL && world.getEnvironment() == Environment.NORMAL) world.setTime(info.sky == WorldInfo.Sky.DAY ? 6000 : 18000);
        world.setGameRule(GameRules.ADVANCE_WEATHER, info.weather);
        if (!info.weather) world.setStorm(false);

        if (info.created == 0) return; // a world from before this plugin keeps the border it has
        double scale = world.getEnvironment() == Environment.NETHER && !world.getName().equals(info.name) ? 8 : 1;
        WorldBorder border = world.getWorldBorder();
        World main = Bukkit.getWorld(info.name);
        Location middle = main == null ? world.getSpawnLocation() : multiverse.spawn(main);
        border.setCenter(middle.getX() / scale, middle.getZ() / scale);
        border.setSize(Math.max(64, borderSize() / scale));
    }

    public int borderSize() {
        return Math.clamp(plugin.getConfig().getInt("worlds.size", 10_000), 100, 1_000_000);
    }

    /** After the owner changed the size for all friends' worlds. */
    public void applyBorders() {
        for (WorldInfo info : worlds.values()) applySettings(info);
    }

    /** Uses this spot as the place people arrive, and takes a new photo of it. */
    public Outcome setSpawn(Player player, WorldInfo info) {
        if (!player.getWorld().getName().equals(info.name)) return new Outcome(false, "Go to " + info.title + " first.");
        multiverse.setSpawn(player.getWorld(), player.getLocation());
        applySettings(info);
        photos.take(info, player.getLocation());
        return new Outcome(true, "People arrive here from now on.");
    }

    public Outcome newPhoto(WorldInfo info) {
        try {
            photos.take(info, multiverse.spawn(open(info)));
            return new Outcome(true, "Taking a new photo...");
        } catch (Multiverse.Failed e) {
            return failed(info.title + " couldn't be opened", e);
        }
    }

    /** Makes a photo for worlds that never had one, as long as they are awake anyway. */
    public void photoIfMissing(WorldInfo info) {
        World world = Bukkit.getWorld(info.name);
        if (world != null && !photos.has(info)) photos.take(info, multiverse.spawn(world));
    }

    // ---- Nether and End of friends' worlds ----

    /** The Nether or End that belongs to a friend's world, made on first use. Null if that isn't possible. */
    @Nullable World linkedWorld(WorldInfo info, Environment environment) {
        String name = info.linkedName(environment);
        World loaded = Bukkit.getWorld(name);
        if (loaded != null) return loaded;
        try {
            if (multiverse.exists(name)) {
                loaded = multiverse.load(name);
            } else {
                WorldKind kind = environment == Environment.NETHER ? WorldKind.NETHER : WorldKind.END;
                World made = loaded = Multiverse.generate(name, kind, String.valueOf(open(info).getSeed()), true);
                arrival(made.getSpawnLocation()).thenAccept(ready -> {
                    try {
                        multiverse.adopt(made, kind);
                        applySettings(info);
                    } catch (Multiverse.Failed e) {
                        plugin.getLogger().warning("Multiverse didn't accept " + name + ": " + e.getMessage());
                    }
                });
            }
            applySettings(info, loaded);
            return loaded;
        } catch (Multiverse.Failed e) {
            plugin.getLogger().warning("Could not open " + name + ": " + e.getMessage());
            return null;
        }
    }

    /** Friends' worlds go back to sleep when nobody is there, so they don't use memory. */
    private void unloadEmpty() {
        if (multiverse == null) return;
        int after = plugin.getConfig().getInt("worlds.sleep-after-minutes", 5);
        for (World world : List.copyOf(Bukkit.getWorlds())) {
            if (isMain(world) || !of(world).isFriendWorld() || !world.getPlayers().isEmpty()) {
                emptyMinutes.remove(world.getName());
            } else if (emptyMinutes.merge(world.getName(), 1, Integer::sum) >= after) {
                emptyMinutes.remove(world.getName());
                multiverse.unload(world.getName());
            }
        }
    }

    public void save() {
        YamlConfiguration data = new YamlConfiguration();
        data.options().setHeader(List.of("Saved by ServerManagement. Change this in the /worlds menu, not here."));
        worlds.forEach((name, info) -> info.save(data.createSection("worlds." + name)));
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save worlds.yml: " + e.getMessage());
        }
    }
}
