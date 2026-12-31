package dev.nolanbetter.servermanagement.world;

import dev.nolanbetter.servermanagement.PlayerService.Person;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.World.Environment;
import org.bukkit.configuration.ConfigurationSection;
import org.jspecify.annotations.Nullable;

/**
 * One world in the list with its settings. A world with a creator works like its own little server.
 * One without, like the overworld, is part of the main server and follows the owner's rules.
 */
public final class WorldInfo {
    public enum Join {
        EVERYONE("Everyone"), INVITED("Invited Players"), NOBODY("Nobody Else");

        public final String title;

        Join(String title) {
            this.title = title;
        }
    }

    public enum Sky {
        NORMAL("Normal"), DAY("Always Day"), NIGHT("Always Night");

        public final String title;

        Sky(String title) {
            this.title = title;
        }
    }

    public record Member(String name, Role role) {}

    /** The name the server and its folder use. */
    public final String name;
    public String title;
    public String kind = "";
    public @Nullable Person creator;
    public long created;
    /** When it was made or last reset. What players had there before that doesn't count anymore. */
    public long since;
    public Environment environment = Environment.NORMAL;
    /** The plugin that generates the land, for worlds that came from Multiverse. */
    @Nullable String generator;
    /** Where people arrive, from Multiverse. Used the next time this world wakes up. */
    @Nullable String importedSpawn;

    public Join join = Join.EVERYONE;
    /** What players without a role of their own can do. */
    public Role others = Role.LOOK;
    public final Map<UUID, Member> members = new LinkedHashMap<>();

    public GameMode gameMode = GameMode.SURVIVAL;
    public Difficulty difficulty = Difficulty.NORMAL;
    public Sky sky = Sky.NORMAL;
    public boolean weather = true;
    public boolean pvp = true;
    public boolean mobs = true;
    public boolean keepInventory;
    /** Whether portals lead to a Nether and End that belong to this world. */
    public boolean portals = true;
    /** Whether the creator and this world's ops can use commands here. */
    public boolean cheats;
    /** Whether everyone here can switch their game mode, not only the creator and ops. */
    public boolean everyoneSwitches;
    /** Whether items, ender chest, XP, health and hunger are separate from the main world. */
    public boolean ownInventory;
    /** Whether chat stays inside this world. */
    public boolean ownChat;
    /** How many players fit in, or 0 for no limit. */
    public int maxPlayers;
    /** Game rules that were changed, by key. The ones with their own setting above are not in here. */
    public final Map<String, String> rules = new TreeMap<>();

    WorldInfo(String name, String title) {
        this.name = name;
        this.title = title;
    }

    /** A new world with the same settings. */
    static WorldInfo copy(String name, String title, WorldInfo from) {
        WorldInfo info = new WorldInfo(name, title);
        info.kind = from.kind;
        info.environment = from.environment;
        info.generator = from.generator;
        info.join = from.join;
        info.others = from.others;
        info.gameMode = from.gameMode;
        info.difficulty = from.difficulty;
        info.sky = from.sky;
        info.weather = from.weather;
        info.pvp = from.pvp;
        info.mobs = from.mobs;
        info.keepInventory = from.keepInventory;
        info.portals = from.portals;
        info.cheats = from.cheats;
        info.everyoneSwitches = from.everyoneSwitches;
        info.ownInventory = from.ownInventory;
        info.ownChat = from.ownChat;
        info.maxPlayers = from.maxPlayers;
        info.rules.putAll(from.rules);
        info.members.putAll(from.members);
        return info;
    }

    /** A world of its own, with its own creator, instead of a part of the main server. */
    public boolean isFriendWorld() {
        return creator != null;
    }

    public boolean madeBy(UUID player) {
        return creator != null && creator.id().equals(player);
    }

    /** The name of this world in another dimension. */
    String linkedName(Environment environment) {
        return switch (environment) {
            case NETHER -> name + "_nether";
            case THE_END -> name + "_the_end";
            default -> name;
        };
    }

    void save(ConfigurationSection to) {
        to.set("title", title);
        to.set("kind", kind.isEmpty() ? null : kind);
        to.set("creator.id", creator == null ? null : creator.id().toString());
        to.set("creator.name", creator == null ? null : creator.name());
        to.set("created", created == 0 ? null : created);
        to.set("since", since == 0 ? null : since);
        to.set("environment", low(environment));
        to.set("generator", generator);
        to.set("imported-spawn", importedSpawn);
        to.set("join", low(join));
        if (creator == null) return;
        to.set("others", low(others));
        to.set("game-mode", low(gameMode));
        to.set("difficulty", low(difficulty));
        to.set("sky", low(sky));
        to.set("weather", weather);
        to.set("pvp", pvp);
        to.set("mobs", mobs);
        to.set("keep-inventory", keepInventory);
        to.set("portals", portals);
        to.set("cheats", cheats);
        to.set("everyone-switches-game-mode", everyoneSwitches);
        to.set("own-inventory", ownInventory);
        to.set("own-chat", ownChat);
        to.set("max-players", maxPlayers);
        rules.forEach((rule, value) -> to.set("game-rules." + rule, value));
        members.forEach((id, member) -> {
            to.set("members." + id + ".name", member.name());
            to.set("members." + id + ".role", low(member.role()));
        });
    }

    static WorldInfo load(String name, ConfigurationSection from) {
        WorldInfo info = new WorldInfo(name, from.getString("title", name));
        info.kind = from.getString("kind", "");
        String creatorId = from.getString("creator.id");
        if (creatorId != null) info.creator = new Person(UUID.fromString(creatorId), from.getString("creator.name", "?"));
        info.created = from.getLong("created");
        info.since = from.getLong("since", info.created);
        // Worlds from version 1.1 only had their type written down.
        info.environment = read(Environment.class, from.getString("environment"), WorldKind.environmentOf(info.kind));
        info.generator = from.getString("generator");
        info.importedSpawn = from.getString("imported-spawn");
        info.join = read(Join.class, from.getString("join"), Join.EVERYONE);
        info.others = read(Role.class, from.getString("others"), Role.LOOK);
        info.gameMode = read(GameMode.class, from.getString("game-mode"), GameMode.SURVIVAL);
        info.difficulty = read(Difficulty.class, from.getString("difficulty"), Difficulty.NORMAL);
        info.sky = read(Sky.class, from.getString("sky"), Sky.NORMAL);
        info.weather = from.getBoolean("weather", true);
        info.pvp = from.getBoolean("pvp", true);
        info.mobs = from.getBoolean("mobs", true);
        info.keepInventory = from.getBoolean("keep-inventory");
        // Before version 2 this was off to begin with, so only believe it if the world was saved by a newer one.
        info.portals = !from.contains("cheats") || from.getBoolean("portals", true);
        info.cheats = from.getBoolean("cheats", info.gameMode == GameMode.CREATIVE);
        info.everyoneSwitches = from.getBoolean("everyone-switches-game-mode");
        info.ownInventory = from.getBoolean("own-inventory");
        info.ownChat = from.getBoolean("own-chat");
        info.maxPlayers = from.getInt("max-players");
        ConfigurationSection rules = from.getConfigurationSection("game-rules");
        if (rules != null) rules.getKeys(false).forEach(rule -> info.rules.put(rule, rules.getString(rule)));
        ConfigurationSection people = from.getConfigurationSection("members");
        if (people != null) {
            for (String id : people.getKeys(false)) {
                info.members.put(UUID.fromString(id),
                    new Member(people.getString(id + ".name", "?"), read(Role.class, people.getString(id + ".role"), Role.LOOK)));
            }
        }
        return info;
    }

    private static String low(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static <E extends Enum<E>> E read(Class<E> type, @Nullable String text, E fallback) {
        if (text == null) return fallback;
        try {
            return Enum.valueOf(type, text.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
