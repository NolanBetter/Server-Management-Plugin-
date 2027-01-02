package dev.nolanbetter.servermanagement.errors;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** A command the way it may be written down: short, and without passwords or private messages. */
final class Typed {
    private static final int WORDS = 3;
    private static final Set<String> PRIVATE = Set.of("login", "l", "log", "register", "reg", "changepassword", "changepass", "password", "unregister", "2fa", "totp",
        "msg", "tell", "w", "whisper", "m", "r", "reply", "mail", "me", "teammsg", "tm", "say");

    private Typed() {}

    static String shorten(String commandLine) {
        String line = commandLine.strip();
        if (!line.startsWith("/")) line = "/" + line;
        List<String> words = List.of(line.split("\\s+"));
        String label = words.getFirst().substring(words.getFirst().lastIndexOf(':') + 1).replace("/", "").toLowerCase(Locale.ROOT);
        if (words.size() > 1 && PRIVATE.contains(label)) return words.getFirst() + " ...";
        return String.join(" ", words.subList(0, Math.min(WORDS, words.size()))) + (words.size() > WORDS ? " ..." : "");
    }
}
