package dev.nolanbetter.servermanagement.world;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.PlayerService.Person;
import dev.nolanbetter.servermanagement.ServerManagement;
import dev.nolanbetter.servermanagement.Text;
import dev.nolanbetter.servermanagement.menu.ClientView;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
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
    /** Copying more than this would take too long and too much storage. */
    private static final long MOST_TO_COPY = 4L << 30;
    private static final List<Environment> DIMENSIONS = List.of(Environment.NETHER, Environment.THE_END, Environment.NORMAL);

    /** What a friend picked on the create page. */
    public static final class Plan {
        public String title = "";
        public String seed = "";
        public WorldKind kind = WorldKind.NORMAL;
        public boolean structures = true;
        /** Holds the settings the new world starts with. */
        public final WorldInfo settings = new WorldInfo("", "");
        private boolean cheatsPicked;

        /** Cheats follow the game mode like in singleplayer, until somebody picks for themselves. */
        public void setGameMode(GameMode gameMode) {
            settings.gameMode = gameMode;
            if (!cheatsPicked) settings.cheats = gameMode == GameMode.CREATIVE;
        }

        public void setCheats(boolean cheats) {
            settings.cheats = cheats;
            cheatsPicked = true;
        }
    }

    private final ServerManagement plugin;
    private final File file;
    /** By folder name. Chat runs on other threads and looks things up in here too. */
    private final Map<String, WorldInfo> worlds = new ConcurrentSkipListMap<>();
    /** Worlds that are being copied or made again right now. */
    private final Set<String> busy = ConcurrentHashMap.newKeySet();
    /** Worlds whose folder is missing. Kept in the file in case it comes back. */
    private final Set<String> gone = ConcurrentHashMap.newKeySet();
    /** Worlds with Fight Bots or other fake players in them. */
    private final Set<String> botWorlds = new HashSet<>();
    private final Map<UUID, Long> lastCreated = new HashMap<>();
    /** When somebody was last in a world or on their way there. */
    private final Map<String, Long> lastUsed = new HashMap<>();
    private final SpawnPhotos photos;
    private final PlayerStates states;
    private boolean multiverseImported;
    private boolean applying;

    public WorldService(ServerManagement plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "worlds.yml");
        this.photos = new SpawnPhotos(plugin);
        this.states = new PlayerStates(plugin, this);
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
        multiverseImported = data.getBoolean("multiverse-imported");
        if (!multiverseImported) importFromMultiverse();
        for (WorldInfo info : worlds.values()) {
            if (info.isFriendWorld() && !WorldFiles.exists(info.name)) {
                gone.add(info.name);
                plugin.getLogger().warning("The folder of the world " + info.title + " is gone, so it isn't in the list.");
            }
        }
        var plugins = plugin.getServer().getPluginManager();
        plugins.registerEvents(new WorldListener(plugin, this), plugin);
        plugins.registerEvents(new VisitorGuard(this), plugin);
        plugins.registerEvents(new WorldPortals(plugin, this), plugin);

        // Bots come back to the world they were in, so that world has to be awake before they do.
        botWorlds.addAll(data.getStringList("bots-in"));
        for (String name : List.copyOf(botWorlds)) {
            WorldInfo info = byName(name);
            WorldInfo parent = parentOf(name);
            if (parent != null) openDimension(parent, name);
            else if (info != null && info.isFriendWorld()) openDimension(info, name);
        }
        Bukkit.getScheduler().runTaskTimer(plugin, this::everyMinute, 20 * 60, 20 * 60);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, WorldFiles::emptyBin);
    }

    /** Saves where everybody is before the server stops. */
    public void stop() {
        for (Player player : Bukkit.getOnlinePlayers()) states.rememberNow(player);
    }

    /** Takes over the worlds that were made with Multiverse, including where people arrive in them. */
    private void importFromMultiverse() {
        File multiverse = new File(plugin.getDataFolder().getParentFile(), "Multiverse-Core/worlds.yml");
        Person owner = plugin.rules().firstOwner();
        if (!multiverse.exists() || owner == null) return; // tried again at the next start, once the owner has been here
        for (MultiverseWorlds.Entry entry : MultiverseWorlds.read(multiverse, plugin.getLogger())) {
            World awake = Bukkit.getWorld(entry.name());
            if (awake != null && isMain(awake)) {
                if (entry.spawn() != null) awake.setSpawnLocation(location(awake, entry.spawn()));
                continue;
            }
            WorldInfo known = worlds.get(entry.name());
            if (known != null && known.isFriendWorld() || parentOf(entry.name()) != null || !WorldFiles.exists(entry.name())) continue;
            WorldInfo info = entry.toWorld();
            info.creator = owner;
            info.cheats = true;
            info.join = known == null ? WorldInfo.Join.EVERYONE : known.join;
            info.others = Role.BUILD;
            worlds.put(info.name, info);
            if (awake != null) {
                info.environment = awake.getEnvironment();
                useImportedSpawn(info, awake);
            }
            plugin.getLogger().info("Took over " + info.title + " from Multiverse.");
        }
        multiverseImported = true;
        save();
    }

    private static Location location(World world, String spawn) {
        double[] at = java.util.Arrays.stream(spawn.split(" ")).mapToDouble(Double::parseDouble).toArray();
        return new Location(world, at[0], at[1], at[2], (float) at[3], (float) at[4]);
    }

    private void useImportedSpawn(WorldInfo info, World world) {
        if (info.importedSpawn == null) return;
        world.setSpawnLocation(location(world, info.importedSpawn));
        info.importedSpawn = null;
        save();
    }

    public SpawnPhotos photos() {
        return photos;
    }

    public PlayerStates states() {
        return states;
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
        for (World world : Bukkit.getWorlds()) {
            WorldInfo info = of(world);
            if (!info.isFriendWorld()) list.add(info);
        }
        for (WorldInfo info : worlds.values()) {
            if (info.isFriendWorld() && !gone.contains(info.name)) list.add(info);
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
        return viewer != null && info.madeBy(viewer.getUniqueId()) ? 4 : 5;
    }

    /** The world new players start in, or its Nether and End. */
    static boolean isMain(World world) {
        NamespacedKey key = world.getKey();
        return world.equals(mainWorld()) || key.equals(NamespacedKey.minecraft("the_nether")) || key.equals(NamespacedKey.minecraft("the_end"));
    }

    static World mainWorld() {
        return Bukkit.getWorlds().getFirst();
    }

    public boolean isMainOverworld(WorldInfo info) {
        return info.name.equals(mainWorld().getName());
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

    /** The world with this folder name, or null if there is none (anymore). */
    public @Nullable WorldInfo byName(String name) {
        WorldInfo info = worlds.get(name);
        if (info != null && info.isFriendWorld()) return gone.contains(name) ? null : info;
        World world = Bukkit.getWorld(name);
        return world == null ? null : of(world);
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
        return worlds.values().stream().filter(info -> info.madeBy(player) && !gone.contains(info.name)).toList();
    }

    public @Nullable WorldInfo byTitle(String title) {
        for (WorldInfo info : all()) {
            if (info.title.equalsIgnoreCase(title) || info.name.equalsIgnoreCase(title)) return info;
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

    /** The worlds with the most players right now. Empty ones are left out. */
    public List<WorldInfo> popular() {
        Map<WorldInfo, Integer> players = new HashMap<>();
        for (WorldInfo info : all()) {
            int there = playersIn(info).size();
            if (there > 0) players.put(info, there);
        }
        return players.keySet().stream().sorted(Comparator.<WorldInfo>comparingInt(players::get).reversed()
            .thenComparing(info -> info.title, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    // ---- who may do what ----

    /** Deleting, resetting and copying a world, and picking its ops: only for its creator and the server owner. */
    public boolean ownsWorld(Player player, WorldInfo info) {
        return plugin.rules().isOwner(player.getUniqueId()) || info.madeBy(player.getUniqueId());
    }

    /** Changing settings, inviting and banning: also for the world's ops. */
    public boolean mayManage(Player player, WorldInfo info) {
        return plugin.rules().isOwner(player.getUniqueId()) || info.isFriendWorld() && role(player.getUniqueId(), info) == Role.OP;
    }

    public Role role(UUID player, WorldInfo info) {
        if (!info.isFriendWorld() || info.madeBy(player) || plugin.rules().isOwner(player)) return Role.OP;
        WorldInfo.Member member = info.members.get(player);
        return member != null ? member.role() : info.others;
    }

    /** Commands such as /give and /time in a friend's world. In the main worlds op decides about those. */
    public boolean mayCheat(Player player, WorldInfo info) {
        return plugin.rules().isOwner(player.getUniqueId())
            || info.isFriendWorld() && info.cheats && role(player.getUniqueId(), info) == Role.OP;
    }

    /** Changing their own game mode, with F3 + F4 or /gamemode. Open to everyone in the main worlds. */
    public boolean maySwitchGameMode(Player player, WorldInfo info) {
        if (!info.isFriendWorld() || plugin.rules().isOwner(player.getUniqueId()) || info.everyoneSwitches) return true;
        return role(player.getUniqueId(), info) == Role.OP && (info.cheats || info.gameMode == GameMode.CREATIVE);
    }

    public boolean mayJoin(Player player, WorldInfo info) {
        if (mayManage(player, info) || isMainOverworld(info)) return true; // there always has to be somewhere to go
        return role(player.getUniqueId(), info) != Role.BANNED && switch (info.join) {
            case EVERYONE -> true;
            case INVITED -> info.members.containsKey(player.getUniqueId());
            case NOBODY -> false;
        };
    }

    /** Why this player can't go there right now, or null if they can. */
    public @Nullable String whyNotJoin(Player player, WorldInfo info) {
        if (busy.contains(info.name)) return info.title + " is being worked on. Try again in a moment.";
        if (!mayJoin(player, info)) {
            return role(player.getUniqueId(), info) == Role.BANNED ? "You are banned from " + info.title + "." : info.title + " isn't open for you.";
        }
        boolean full = info.maxPlayers > 0 && !mayManage(player, info) && of(player.getWorld()) != info && playersIn(info).size() >= info.maxPlayers;
        return full ? info.title + " is full (" + info.maxPlayers + " players)." : null;
    }

    // ---- going there ----

    /** Sends the player to where they last were in this world, or to its spawn if they are already there. */
    public void join(Player player, WorldInfo info, Consumer<Outcome> then) {
        String problem = whyNotJoin(player, info);
        if (problem != null) {
            then.accept(new Outcome(false, problem));
            return;
        }
        boolean here = of(player.getWorld()) == info;
        Location last = here ? null : states.lastSpot(player, info);
        Location spot;
        try {
            spot = last != null ? last : spawn(open(info));
        } catch (WorldFiles.Failed e) {
            then.accept(failed(info.title + " couldn't be opened", e));
            return;
        }
        lastUsed.put(spot.getWorld().getName(), System.currentTimeMillis()); // so it doesn't fall asleep on the way there
        arrival(spot, last != null).thenCompose(player::teleportAsync).thenAccept(arrived -> {
            if (!arrived) {
                then.accept(new Outcome(false, "You couldn't be sent to " + info.title + "."));
                return;
            }
            if (!here && !info.isFriendWorld()) states.restoreGameMode(player, info);
            then.accept(new Outcome(true, (last != null ? "Welcome back to " : "Welcome to ") + info.title + "."));
        });
    }

    static Location spawn(World world) {
        return world.getSpawnLocation().add(0.5, 0, 0.5);
    }

    /**
     * A safe place next to this one, loading the area first without holding up the server.
     *
     * @param exact stay at this very spot as long as there is no block in the way, even in the air or in water
     */
    private static CompletableFuture<Location> arrival(Location wanted, boolean exact) {
        List<CompletableFuture<?>> chunks = new ArrayList<>();
        int chunkX = wanted.getBlockX() >> 4, chunkZ = wanted.getBlockZ() >> 4;
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) chunks.add(wanted.getWorld().getChunkAtAsync(chunkX + x, chunkZ + z));
        }
        return CompletableFuture.allOf(chunks.toArray(CompletableFuture[]::new))
            .thenApply(done -> exact && !SafeSpot.isInsideBlocks(wanted) ? wanted : SafeSpot.near(wanted));
    }

    /** Loads the world if nobody has been there for a while, and gives it its settings. */
    World open(WorldInfo info) throws WorldFiles.Failed {
        lastUsed.put(info.name, System.currentTimeMillis());
        World world = Bukkit.getWorld(info.name);
        if (world != null) return world;
        if (busy.contains(info.name)) throw new WorldFiles.Failed("It is being worked on");
        world = WorldFiles.load(info.name, info.environment, info.generator);
        useImportedSpawn(info, world);
        applySettings(info);
        return world;
    }

    /** One of the dimensions of a world by its folder name, or null if that doesn't belong to it. */
    @Nullable World openDimension(WorldInfo info, String name) {
        World awake = Bukkit.getWorld(name);
        if (awake != null) return of(awake) == info || !info.isFriendWorld() && isMain(awake) ? awake : null;
        if (!info.isFriendWorld()) return null;
        Environment environment = PlayerStates.environmentOf(name, info);
        try {
            if (name.equals(info.name)) return open(info);
            return name.equals(info.linkedName(environment)) && WorldFiles.exists(name) ? linkedWorld(info, environment) : null;
        } catch (WorldFiles.Failed e) {
            plugin.getLogger().warning("Could not open " + name + ": " + e.getMessage());
            return null;
        }
    }

    public void sendHome(Player player, String why) {
        arrival(spawn(mainWorld()), false).thenCompose(player::teleportAsync);
        player.sendMessage(Text.info(why));
    }

    /** Sends away everyone who isn't allowed in anymore. Call after changing who may join. */
    public void checkVisitors(WorldInfo info) {
        for (Player player : playersIn(info)) {
            if (!mayJoin(player, info)) sendHome(player, info.title + " isn't open for you anymore.");
        }
    }

    // ---- making worlds ----

    public int limit() {
        return Math.clamp(plugin.getConfig().getInt("worlds.per-player", 5), 0, 50);
    }

    public boolean creatingAllowed() {
        return plugin.getConfig().getBoolean("worlds.friends-can-create", true);
    }

    /** Why this player can't make a world right now, or null if they can. */
    public @Nullable String whyNoNewWorld(Player player) {
        if (plugin.rules().isOwner(player.getUniqueId())) return null;
        if (!creatingAllowed()) return "Making worlds is turned off right now.";
        if (!mayEverMake(player)) return "Players from the browser can't make worlds here.";
        int made = madeBy(player.getUniqueId()).size();
        if (made >= limit()) return "You already have " + made + " of " + limit() + (limit() == 1 ? " world." : " worlds.");
        return whyWait(player);
    }

    /** Anybody can join from a website, so the owner decides if those players may fill up the server with worlds. */
    public boolean mayEverMake(Player player) {
        return !plugin.isBrowser(player) || plugin.web().mayMakeWorlds();
    }

    private @Nullable String whyWait(Player player) {
        if (plugin.rules().isOwner(player.getUniqueId())) return null;
        long wait = CREATE_COOLDOWN - (System.currentTimeMillis() - lastCreated.getOrDefault(player.getUniqueId(), 0L));
        return wait > 0 ? "Wait " + (wait / 1000 + 1) + " more seconds before making or resetting another world." : null;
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
        info.environment = plan.kind.environment;
        info.creator = new Person(player.getUniqueId(), player.getName());
        info.created = System.currentTimeMillis();
        if (plan.kind.environment != Environment.NORMAL) info.portals = false;
        lastCreated.put(player.getUniqueId(), System.currentTimeMillis());
        generate(info, plan.kind, plan.seed, plan.structures, made -> {
            if (!made) {
                then.accept(new Outcome(false, "Your world couldn't be made. The console says why."));
                return;
            }
            plugin.activity().add(player.getName(), "made the world " + title, false);
            then.accept(new Outcome(true, title + " is ready."));
        });
    }

    /** Makes the land for a new or reset world and puts it in the list. */
    private void generate(WorldInfo info, WorldKind kind, String seed, boolean structures, Consumer<Boolean> then) {
        World world;
        busy.add(info.name);
        try {
            world = WorldFiles.generate(info.name, kind, seed, structures);
        } catch (WorldFiles.Failed e) {
            busy.remove(info.name);
            plugin.getLogger().warning("Could not make " + info.title + ": " + e.getMessage());
            then.accept(false);
            return;
        }
        info.since = System.currentTimeMillis();
        worlds.put(info.name, info);
        gone.remove(info.name);
        firstSpawn(world, kind).whenComplete((spawn, error) -> {
            busy.remove(info.name);
            if (error != null) {
                plugin.getLogger().warning("Could not find a spawn in " + info.title + ": " + error);
                then.accept(false);
                return;
            }
            world.setSpawnLocation(spawn);
            save();
            applySettings(info);
            photos.take(info, spawn);
            then.accept(true);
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
        }, false);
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

    /** Folder name, such as "nolan_sky_castle". */
    private String folderName(String player, String title) {
        String base = (player + "_" + title).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        String name = base;
        for (int i = 2; worlds.containsKey(name) || parentOf(name) != null || WorldFiles.exists(name)
            || WorldFiles.exists(name + "_nether") || WorldFiles.exists(name + "_the_end"); i++) name = base + "_" + i;
        return name;
    }

    // ---- deleting, resetting and copying ----

    public Outcome delete(WorldInfo info, String by) {
        String problem = clearOut(info, false);
        if (problem == null) problem = discardFiles(info);
        if (problem != null) return new Outcome(false, problem);
        worlds.remove(info.name);
        photos.forget(info);
        save();
        plugin.activity().add(by, "deleted the world " + info.title, false);
        return new Outcome(true, info.title + " is deleted.");
    }

    /** Whether this world was made with this plugin, so it knows how to make it again. */
    public boolean canReset(WorldInfo info) {
        return info.isFriendWorld() && info.created != 0 && WorldKind.byTitle(info.kind) != null;
    }

    /** The seed of a world, waking it up if needed. Empty if that doesn't work. */
    public String seed(WorldInfo info) {
        try {
            return String.valueOf(open(info).getSeed());
        } catch (WorldFiles.Failed e) {
            return "";
        }
    }

    /** Makes the world again from nothing, with the same settings and players. */
    public void reset(@Nullable Player player, String by, WorldInfo info, String seed, Consumer<Outcome> then) {
        WorldKind kind = WorldKind.byTitle(info.kind);
        String problem = !canReset(info) || kind == null ? "This world can't be made again, because it came from another plugin."
            : player == null ? null : whyWait(player);
        if (problem != null) {
            then.accept(new Outcome(false, problem));
            return;
        }
        boolean structures;
        try {
            structures = open(info).canGenerateStructures();
        } catch (WorldFiles.Failed e) {
            structures = true;
        }
        problem = clearOut(info, false);
        if (problem == null) problem = discardFiles(info);
        if (problem != null) {
            then.accept(new Outcome(false, problem));
            return;
        }
        if (player != null) lastCreated.put(player.getUniqueId(), System.currentTimeMillis());
        photos.forget(info);
        generate(info, kind, seed, structures, made -> {
            if (made) plugin.activity().add(by, "reset the world " + info.title, false);
            then.accept(made ? new Outcome(true, info.title + " is brand new again.")
                : new Outcome(false, info.title + " couldn't be made again. The console says why."));
        });
    }

    /** Makes a second world with the same land, settings and players. */
    public void copy(Player player, WorldInfo info, String title, Consumer<Outcome> then) {
        String problem = checkTitle(title, null);
        if (problem == null) problem = whyNoNewWorld(player);
        if (problem == null && !info.isFriendWorld()) problem = "Only worlds from this menu can be copied.";
        if (problem == null) problem = clearOut(info, true);
        if (problem != null) {
            then.accept(new Outcome(false, problem));
            return;
        }
        WorldInfo copy = WorldInfo.copy(folderName(player.getName(), title.strip()), title.strip(), info);
        copy.creator = new Person(player.getUniqueId(), player.getName());
        copy.members.remove(player.getUniqueId());
        copy.created = copy.since = System.currentTimeMillis();
        lastCreated.put(player.getUniqueId(), System.currentTimeMillis());
        busy.add(info.name);
        Map<Path, Path> folders = new LinkedHashMap<>();
        for (Environment environment : DIMENSIONS) {
            Path from = WorldFiles.folder(info.linkedName(environment));
            if (Files.isDirectory(from)) folders.put(from, WorldFiles.folder(copy.linkedName(environment)));
        }
        CompletableFuture.runAsync(() -> {
            try {
                long size = 0;
                for (Path from : folders.keySet()) size += WorldFiles.size(from);
                if (size > MOST_TO_COPY) throw new IOException("it is " + (size >> 20) + " MB and the most is " + (MOST_TO_COPY >> 20) + " MB");
                for (var folder : folders.entrySet()) WorldFiles.copy(folder.getKey(), folder.getValue());
            } catch (IOException e) {
                for (Path to : folders.values()) {
                    try {
                        WorldFiles.delete(to);
                    } catch (IOException ignored) {
                        plugin.getLogger().warning("A half copied world is left in " + to);
                    }
                }
                throw new CompletionException(e);
            }
        }).whenCompleteAsync((done, error) -> {
            busy.remove(info.name);
            if (error != null) {
                String why = error.getCause() == null ? error.toString() : error.getCause().getMessage();
                plugin.getLogger().warning("Could not copy " + info.title + ": " + why);
                then.accept(new Outcome(false, info.title + " couldn't be copied: " + why + "."));
                return;
            }
            worlds.put(copy.name, copy);
            photos.copy(info, copy);
            save();
            plugin.activity().add(player.getName(), "copied the world " + info.title + " to " + copy.title, false);
            then.accept(new Outcome(true, copy.title + " is ready."));
        }, Bukkit.getScheduler().getMainThreadExecutor(plugin));
    }

    /** Sends everybody to the main spawn and puts all dimensions of the world to sleep. Returns what went wrong, or null. */
    private @Nullable String clearOut(WorldInfo info, boolean save) {
        if (!info.isFriendWorld()) return "Only worlds from this menu can do that.";
        if (busy.contains(info.name)) return info.title + " is being worked on. Try again in a moment.";
        Location home = SafeSpot.near(spawn(mainWorld()));
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (of(player.getWorld()) != info) continue;
            plugin.menu().close(player);
            player.teleport(home);
        }
        for (Environment environment : DIMENSIONS) {
            if (!WorldFiles.unload(info.linkedName(environment), save)) return "Somebody is still in " + info.title + ". Try again in a moment.";
        }
        return null;
    }

    private @Nullable String discardFiles(WorldInfo info) {
        try {
            for (Environment environment : DIMENSIONS) {
                Path bin = WorldFiles.discard(info.linkedName(environment));
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    try {
                        WorldFiles.delete(bin);
                    } catch (IOException e) {
                        plugin.getLogger().warning("Could not delete " + bin + " yet: " + e.getMessage());
                    }
                });
            }
            return null;
        } catch (IOException e) {
            plugin.getLogger().warning("Could not remove the files of " + info.title + ": " + e);
            return "The files of " + info.title + " couldn't be removed. The console says why.";
        }
    }

    private Outcome failed(String what, WorldFiles.Failed error) {
        plugin.getLogger().warning(what + ": " + error.getMessage());
        return new Outcome(false, what + ". The console says why.");
    }

    // ---- settings ----

    /** Hands a world to somebody else, who can then manage it. */
    public Outcome give(WorldInfo info, Person to, String by) {
        if (!info.isFriendWorld()) return new Outcome(false, info.title + " always stays yours.");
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
        for (Player player : playersIn(info)) states.settle(player, null); // own inventory may have been switched
        plugin.rulesChanged();
    }

    /** Puts everybody who can't pick for themselves in the new game mode of the world. */
    public void gameModeChanged(WorldInfo info) {
        changed(info);
        for (Player player : playersIn(info)) {
            if (!states.isVisiting(player)) player.setGameMode(info.gameMode);
        }
    }

    private void applySettings(WorldInfo info) {
        if (!info.isFriendWorld()) return;
        for (Environment environment : DIMENSIONS) {
            World world = Bukkit.getWorld(info.linkedName(environment));
            if (world != null) applySettings(info, world);
        }
    }

    private void applySettings(WorldInfo info, World world) {
        applying = true;
        try {
            world.setDifficulty(info.difficulty);
            world.setGameRule(GameRules.PVP, info.pvp);
            world.setGameRule(GameRules.KEEP_INVENTORY, info.keepInventory);
            world.setGameRule(GameRules.SPAWN_MOBS, info.mobs);
            world.setGameRule(GameRules.ADVANCE_TIME, info.sky == WorldInfo.Sky.NORMAL);
            // The Nether and the End have no time of day.
            if (info.sky != WorldInfo.Sky.NORMAL && world.getEnvironment() == Environment.NORMAL) {
                world.setTime(info.sky == WorldInfo.Sky.DAY ? 6000 : 18000);
            }
            world.setGameRule(GameRules.ADVANCE_WEATHER, info.weather);
            if (!info.weather) world.setStorm(false);
            info.rules.forEach((key, value) -> {
                GameRule<?> rule = GameRuleList.byKey(key);
                if (rule != null) GameRuleList.set(world, rule, value);
            });
        } finally {
            applying = false;
        }

        if (info.created == 0) return; // a world from before this plugin keeps the border it has
        double scale = world.getEnvironment() == Environment.NETHER && !world.getName().equals(info.name) ? 8 : 1;
        WorldBorder border = world.getWorldBorder();
        World main = Bukkit.getWorld(info.name);
        if (main == null) return; // set when it wakes up
        border.setCenter(main.getSpawnLocation().getX() / scale, main.getSpawnLocation().getZ() / scale);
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
        player.getWorld().setSpawnLocation(player.getLocation());
        applySettings(info);
        photos.take(info, player.getLocation());
        return new Outcome(true, "People arrive here from now on.");
    }

    public Outcome newPhoto(WorldInfo info) {
        try {
            photos.take(info, spawn(open(info)));
            return new Outcome(true, "Taking a new photo...");
        } catch (WorldFiles.Failed e) {
            return failed(info.title + " couldn't be opened", e);
        }
    }

    /** Makes a photo for worlds that never had one, as long as they are awake anyway. */
    public void photoIfMissing(WorldInfo info) {
        World world = Bukkit.getWorld(info.name);
        if (world != null && !photos.has(info)) photos.take(info, spawn(world));
    }

    // ---- game rules ----

    /** What a game rule is set to, also while the world is asleep. */
    public String rule(WorldInfo info, GameRule<?> rule) {
        World world = Bukkit.getWorld(info.name);
        if (world != null) return String.valueOf(world.getGameRuleValue(rule));
        if (rule == GameRules.PVP) return String.valueOf(info.pvp);
        if (rule == GameRules.KEEP_INVENTORY) return String.valueOf(info.keepInventory);
        if (rule == GameRules.SPAWN_MOBS) return String.valueOf(info.mobs);
        if (rule == GameRules.ADVANCE_WEATHER) return String.valueOf(info.weather);
        String key = GameRuleList.key(rule);
        if (rule == GameRules.ADVANCE_TIME && !info.rules.containsKey(key)) return String.valueOf(info.sky == WorldInfo.Sky.NORMAL);
        return info.rules.getOrDefault(key, String.valueOf(rule.getDefaultValue()));
    }

    /** Changes a game rule from the menu. Returns false if the game doesn't accept the value. */
    public boolean setRule(WorldInfo info, GameRule<?> rule, String value) {
        World world = Bukkit.getWorld(info.name);
        if (world != null && !GameRuleList.set(world, rule, value)) return false;
        if (info.isFriendWorld()) {
            noteRule(info, rule, value);
            changed(info);
        }
        return true;
    }

    /** Keeps the menu, the saved settings and the world's Nether and End the same after a /gamerule. */
    void ruleChanged(World world, GameRule<?> rule, String value) {
        WorldInfo info = of(world);
        if (applying || !info.isFriendWorld()) return;
        noteRule(info, rule, value);
        save();
        Bukkit.getScheduler().runTask(plugin, () -> applySettings(info));
    }

    private static void noteRule(WorldInfo info, GameRule<?> rule, String value) {
        boolean on = Boolean.parseBoolean(value);
        if (rule == GameRules.PVP) info.pvp = on;
        else if (rule == GameRules.KEEP_INVENTORY) info.keepInventory = on;
        else if (rule == GameRules.SPAWN_MOBS) info.mobs = on;
        else if (rule == GameRules.ADVANCE_WEATHER) info.weather = on;
        else if (rule == GameRules.ADVANCE_TIME && on) {
            info.sky = WorldInfo.Sky.NORMAL;
            info.rules.remove(GameRuleList.key(rule));
        } else info.rules.put(GameRuleList.key(rule), value);
    }

    /** Takes over a /difficulty that was used in a friend's world. */
    void readDifficulty(World world) {
        WorldInfo info = of(world);
        if (!info.isFriendWorld() || info.difficulty == world.getDifficulty()) return;
        info.difficulty = world.getDifficulty();
        changed(info);
    }

    // ---- Nether and End of friends' worlds ----

    /** The Nether or End that belongs to a friend's world, made on first use. Null if that isn't possible. */
    @Nullable World linkedWorld(WorldInfo info, Environment environment) {
        String name = info.linkedName(environment);
        lastUsed.put(name, System.currentTimeMillis());
        World loaded = Bukkit.getWorld(name);
        if (loaded != null) return loaded;
        if (busy.contains(info.name)) return null;
        try {
            loaded = WorldFiles.exists(name) ? WorldFiles.load(name, environment, null)
                : WorldFiles.generate(name, environment == Environment.NETHER ? WorldKind.NETHER : WorldKind.END, seed(info), true);
            applySettings(info, loaded);
            return loaded;
        } catch (WorldFiles.Failed e) {
            plugin.getLogger().warning("Could not open " + name + ": " + e.getMessage());
            return null;
        }
    }

    // ---- once a minute ----

    private void everyMinute() {
        // In case of a crash everybody only loses the last minute of where they were.
        for (Player player : Bukkit.getOnlinePlayers()) states.rememberNow(player);
        unloadEmpty();
        noteBots();
    }

    /** Friends' worlds go back to sleep when nobody is there, so they don't use memory. */
    private void unloadEmpty() {
        long now = System.currentTimeMillis(), after = plugin.getConfig().getInt("worlds.sleep-after-minutes", 2) * 60_000L;
        for (World world : List.copyOf(Bukkit.getWorlds())) {
            WorldInfo info = of(world);
            if (!info.isFriendWorld()) continue;
            if (!world.getPlayers().isEmpty() || busy.contains(info.name) || photos.isBusy(info)) {
                lastUsed.put(world.getName(), now);
            } else if (now - lastUsed.computeIfAbsent(world.getName(), name -> now) >= after) {
                lastUsed.remove(world.getName());
                WorldFiles.unload(world.getName(), true);
            }
        }
    }

    /** Writes down which worlds have bots in them, for the next start. */
    private void noteBots() {
        Set<String> now = new HashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!ClientView.isRealPlayer(player) && of(player.getWorld()).isFriendWorld()) now.add(player.getWorld().getName());
        }
        if (now.equals(botWorlds)) return;
        botWorlds.clear();
        botWorlds.addAll(now);
        save();
    }

    /** A bot just showed up in this world. Written down right away, because the server could stop any moment. */
    void botArrived(World world) {
        if (of(world).isFriendWorld() && botWorlds.add(world.getName())) save();
    }

    public void save() {
        YamlConfiguration data = new YamlConfiguration();
        data.options().setHeader(List.of("Saved by ServerManagement. Change this in the /worlds menu, not here."));
        data.set("multiverse-imported", multiverseImported);
        data.set("bots-in", List.copyOf(botWorlds));
        worlds.forEach((name, info) -> info.save(data.createSection("worlds." + name)));
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save worlds.yml: " + e.getMessage());
        }
    }
}
