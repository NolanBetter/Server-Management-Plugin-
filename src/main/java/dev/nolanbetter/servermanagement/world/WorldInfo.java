package dev.nolanbetter.servermanagement.world;

import dev.nolanbetter.servermanagement.PlayerService.Person;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.jspecify.annotations.Nullable;

/**
 * One world in the list with its settings. A world with a creator belongs to that friend.
 * One without, like the overworld, belongs to the server owner.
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

    /** The name Multiverse and Bukkit use. */
    public final String name;
    public String title;
    public String kind = "";
    public @Nullable Person creator;
    public long created;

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
    public boolean portals;

    WorldInfo(String name, String title) {
        this.name = name;
        this.title = title;
    }

    /** A new world with the same settings. */
    static WorldInfo copy(String name, String title, WorldInfo from) {
        WorldInfo info = new WorldInfo(name, title);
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
        return info;
    }

    public boolean isFriendWorld() {
        return creator != null;
    }

    /** The name of this world in another dimension. */
    String linkedName(World.Environment environment) {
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
        info.join = read(Join.class, from.getString("join"), Join.EVERYONE);
        info.others = read(Role.class, from.getString("others"), Role.LOOK);
        info.gameMode = read(GameMode.class, from.getString("game-mode"), GameMode.SURVIVAL);
        info.difficulty = read(Difficulty.class, from.getString("difficulty"), Difficulty.NORMAL);
        info.sky = read(Sky.class, from.getString("sky"), Sky.NORMAL);
        info.weather = from.getBoolean("weather", true);
        info.pvp = from.getBoolean("pvp", true);
        info.mobs = from.getBoolean("mobs", true);
        info.keepInventory = from.getBoolean("keep-inventory");
        info.portals = from.getBoolean("portals");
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
