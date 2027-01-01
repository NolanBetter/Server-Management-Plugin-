package dev.nolanbetter.servermanagement;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/** Works out which rule a typed command falls under, including commands hidden inside /execute. */
public final class CommandScanner {
    /** Commands whose arguments decide what they do, like "/give X tnt" or "/setblock ~ ~ ~ command_block". */
    private static final Set<String> READ_ARGUMENTS = Set.of(
        "give", "summon", "item", "i", "loot", "setblock", "fill", "clone", "place", "data", "execute", "replaceitem", "more", "kit", "createkit");
    /** Commands that can carry another command after the word "run". */
    private static final Set<String> CARRIES_COMMAND = Set.of("execute", "return");

    private final Function<Feature, Set<String>> commands;
    private final Function<String, Set<String>> aliases;

    /**
     * @param commands the command names behind each feature
     * @param aliases  every other name of a command, so "/eban" is seen as "/ban"
     */
    public CommandScanner(Function<Feature, Set<String>> commands, Function<String, Set<String>> aliases) {
        this.commands = commands;
        this.aliases = aliases;
    }

    /** The first feature this command needs that the sender doesn't have, or null if it is fine. */
    public @Nullable Feature findBlocked(String commandLine, Predicate<Feature> allowed) {
        String line = commandLine.strip();
        if (line.startsWith("/")) line = line.substring(1).stripLeading();
        String[] words = line.toLowerCase(Locale.ROOT).split("\\s+");
        Feature blocked = check(words, 0, allowed);
        if (blocked != null || !CARRIES_COMMAND.contains(plainName(words[0]))) return blocked;
        for (int i = 1; i < words.length; i++) {
            if (words[i].equals("run") && i + 1 < words.length) {
                blocked = check(words, i + 1, allowed);
            } else if (words[i].equals("summon") && !allowed.test(Feature.MOBS)) {
                blocked = Feature.MOBS; // "/execute summon creeper run ..."
            }
            if (blocked != null) return blocked;
        }
        return null;
    }

    /** The command itself and any others it carries, such as "execute" and "kill" for "/execute as Bob run kill @s". */
    public static List<String> labels(String commandLine) {
        String line = commandLine.strip().toLowerCase(Locale.ROOT);
        if (line.startsWith("/")) line = line.substring(1).stripLeading();
        String[] words = line.split("\\s+");
        List<String> labels = new ArrayList<>(List.of(words[0]));
        if (!CARRIES_COMMAND.contains(plainName(words[0]))) return labels;
        for (int i = 1; i < words.length - 1; i++) {
            if (words[i].equals("run")) labels.add(words[i + 1]);
        }
        return labels;
    }

    /** How many particles a command makes at once, or 0. The number comes last, or right before "force" or "normal". */
    public static long particles(String commandLine) {
        if (labels(commandLine).stream().noneMatch(label -> plainName(label).equals("particle"))) return 0;
        List<String> words = List.of(commandLine.strip().toLowerCase(Locale.ROOT).split("\\s+"));
        int end = Math.max(words.lastIndexOf("force"), words.lastIndexOf("normal"));
        String count = end > 0 ? words.get(end - 1) : words.getLast();
        return count.matches("\\d{1,18}") ? Long.parseLong(count) : 0;
    }

    /** Whether the command itself, whatever its arguments, is behind a rule the player doesn't pass. */
    public boolean isHidden(String label, Predicate<Feature> allowed) {
        Set<String> names = names(label.toLowerCase(Locale.ROOT));
        for (Feature feature : Feature.values()) {
            if (!allowed.test(feature) && matches(feature, names)) return true;
        }
        return false;
    }

    private @Nullable Feature check(String[] words, int start, Predicate<Feature> allowed) {
        String label = words[start];
        Set<String> names = names(label);
        boolean onlyReading = names.contains("data") && start + 1 < words.length && words[start + 1].equals("get");
        for (Feature feature : Feature.values()) {
            if (!onlyReading && matches(feature, names) && !allowed.test(feature)) return feature;
        }
        // WorldEdit commands start with a second slash, such as "//set tnt".
        boolean readArguments = label.startsWith("/") || names.stream().anyMatch(READ_ARGUMENTS::contains);
        if (!readArguments) return null;
        String arguments = String.join(" ", java.util.Arrays.asList(words).subList(start + 1, words.length));
        for (Feature feature : Feature.values()) {
            if (feature.argument != null && feature.argument.matcher(arguments).find() && !allowed.test(feature)) return feature;
        }
        return null;
    }

    private boolean matches(Feature feature, Set<String> names) {
        Set<String> behindRule = commands.apply(feature);
        return names.stream().anyMatch(behindRule::contains);
    }

    /** Every name of a command, without the plugin in front. */
    public Set<String> names(String label) {
        Set<String> names = new java.util.HashSet<>(aliases.apply(label));
        names.add(plainName(label));
        return names;
    }

    /** "minecraft:op" and "/op" both become "op". */
    static String plainName(String label) {
        String name = label.startsWith("/") ? label.substring(1) : label;
        return name.substring(name.lastIndexOf(':') + 1);
    }
}
