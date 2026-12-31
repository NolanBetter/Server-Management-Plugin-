package dev.nolanbetter.servermanagement.world;

import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/** Keeps commands like /kill @e and /give Bob inside the world they are typed in. */
public final class CommandFence {
    private static final Pattern SELECTOR = Pattern.compile("(?<![A-Za-z0-9_])@[aeprn](?![A-Za-z0-9_])(\\[)?");
    private static final Pattern ID = Pattern.compile("[0-9a-fA-F]+(-[0-9a-fA-F]+){4}");

    private CommandFence() {}

    /**
     * Gives every selector a distance, because the game then only looks in the world of the command.
     * Without one, "@e" means everything on the whole server.
     */
    public static String limitSelectors(String command) {
        Matcher selector = SELECTOR.matcher(command);
        StringBuilder limited = new StringBuilder();
        int done = 0;
        while (selector.find()) {
            limited.append(command, done, selector.end());
            done = selector.end();
            if (selector.group(1) == null) {
                limited.append("[distance=0..]");
            } else {
                String options = options(command, done);
                if (!options.matches("(?s)(.*,)?\\s*distance\\s*=.*")) limited.append(options.isBlank() ? "distance=0.." : "distance=0..,");
            }
        }
        return limited.append(command, done, command.length()).toString();
    }

    /** What is between the brackets that open just before this position. Skips over quoted text and nested brackets. */
    private static String options(String command, int start) {
        int depth = 1;
        char quote = 0;
        for (int i = start; i < command.length(); i++) {
            char at = command.charAt(i);
            if (quote != 0) {
                if (at == '\\') i++;
                else if (at == quote) quote = 0;
            } else if (at == '"' || at == '\'') quote = at;
            else if (at == '[' || at == '{') depth++;
            else if ((at == ']' || at == '}') && --depth == 0) return command.substring(start, i);
        }
        return command.substring(start);
    }

    /**
     * Looks for something in the command that is in another world.
     *
     * @param elsewhere says what a player name, id or world name in the command stands for if that is in another
     *                  world, such as "Bob", or null if it is fine
     * @return what was found, or null
     */
    public static @Nullable String findOutside(String command, Function<String, @Nullable String> elsewhere) {
        String[] words = command.strip().split("\\s+");
        for (int i = 1; i < words.length; i++) {
            String word = words[i].replaceAll("^[\"']+|[\"']+$", "");
            String found = word.isEmpty() ? null : elsewhere.apply(word);
            if (found != null) return found;
        }
        return null;
    }

    static boolean isId(String word) {
        return ID.matcher(word).matches();
    }
}
