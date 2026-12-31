package dev.nolanbetter.servermanagement.world;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.bukkit.GameRule;
import org.bukkit.GameRules;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.jspecify.annotations.Nullable;

/** Reads and writes any game rule as text, and knows how high the ones that could freeze the server may go. */
public final class GameRuleList {
    /** All worlds share one server, so nobody gets to slow it down for the rest. */
    private static final Map<GameRule<Integer>, Integer> HIGHEST = Map.of(
        GameRules.RANDOM_TICK_SPEED, 100,
        GameRules.MAX_BLOCK_MODIFICATIONS, 100_000,
        GameRules.MAX_COMMAND_SEQUENCE_LENGTH, 65_536,
        GameRules.MAX_COMMAND_FORKS, 65_536,
        GameRules.MAX_ENTITY_CRAMMING, 1_000);

    private GameRuleList() {}

    /** Every rule this server knows, by name. */
    public static List<GameRule<?>> all() {
        return Registry.GAME_RULE.stream().<GameRule<?>>map(rule -> rule).sorted(Comparator.comparing(GameRuleList::key)).toList();
    }

    public static String key(GameRule<?> rule) {
        return rule.getKey().getKey();
    }

    /** "keep_inventory" becomes "Keep Inventory". */
    public static String title(GameRule<?> rule) {
        StringBuilder title = new StringBuilder();
        for (String word : key(rule).split("_")) {
            if (!title.isEmpty()) title.append(' ');
            title.append(word.equals("pvp") ? "PvP" : word.equals("tnt") ? "TNT" : Character.toUpperCase(word.charAt(0)) + word.substring(1));
        }
        return title.toString();
    }

    public static boolean isSwitch(GameRule<?> rule) {
        return rule.getType() == Boolean.class;
    }

    static @Nullable GameRule<?> byKey(String key) {
        NamespacedKey name = NamespacedKey.fromString(key);
        return name == null ? null : Registry.GAME_RULE.get(name);
    }

    /** The highest number allowed in friends' worlds. */
    public static int highest(GameRule<?> rule) {
        return HIGHEST.getOrDefault(rule, Integer.MAX_VALUE);
    }

    /** The value itself, or the highest one allowed if it is over that. */
    static String limited(GameRule<?> rule, String value) {
        if (isSwitch(rule)) return value;
        try {
            return String.valueOf(Math.min(Integer.parseInt(value), highest(rule)));
        } catch (NumberFormatException e) {
            return value;
        }
    }

    /** Returns false if the game doesn't accept this value. */
    @SuppressWarnings("unchecked")
    static boolean set(World world, GameRule<?> rule, String value) {
        try {
            return isSwitch(rule) ? world.setGameRule((GameRule<Boolean>) rule, Boolean.parseBoolean(value))
                : world.setGameRule((GameRule<Integer>) rule, Integer.parseInt(value));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
