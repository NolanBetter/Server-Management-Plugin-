package dev.nolanbetter.servermanagement;

import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/** Reads and writes times like "1d12h". */
public final class Durations {
    private static final Pattern PART = Pattern.compile("(\\d{1,6})(mo|[smhdwy])");

    private Durations() {}

    /** Null when the text is not a time. */
    public static @Nullable Duration parse(String text) {
        String input = text.toLowerCase(Locale.ROOT).replace(" ", "");
        if (input.isEmpty()) return null;
        Matcher matcher = PART.matcher(input);
        Duration total = Duration.ZERO;
        int end = 0;
        while (matcher.find()) {
            if (matcher.start() != end) return null;
            long amount = Long.parseLong(matcher.group(1));
            total = total.plus(switch (matcher.group(2)) {
                case "s" -> Duration.ofSeconds(amount);
                case "m" -> Duration.ofMinutes(amount);
                case "h" -> Duration.ofHours(amount);
                case "d" -> Duration.ofDays(amount);
                case "w" -> Duration.ofDays(amount * 7);
                case "mo" -> Duration.ofDays(amount * 30);
                default -> Duration.ofDays(amount * 365);
            });
            end = matcher.end();
        }
        return end == input.length() && total.isPositive() ? total : null;
    }

    public static boolean isForever(String text) {
        return switch (text.toLowerCase(Locale.ROOT).trim()) {
            case "", "forever", "perm", "permanent" -> true;
            default -> false;
        };
    }

    /** The two biggest units, such as "3d 4h". */
    public static String format(Duration duration) {
        long seconds = Math.max(0, duration.toSeconds());
        long days = seconds / 86400, hours = seconds / 3600 % 24, minutes = seconds / 60 % 60;
        if (days > 0) return days + "d" + (hours > 0 ? " " + hours + "h" : "");
        if (hours > 0) return hours + "h" + (minutes > 0 ? " " + minutes + "m" : "");
        if (minutes > 0) return minutes + "m";
        return seconds + "s";
    }
}
