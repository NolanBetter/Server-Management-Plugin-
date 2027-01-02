package dev.nolanbetter.servermanagement.errors;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** The errors since the server started, where the same error a hundred times is only written down once. */
final class ErrorReport {
    private static final int MOST_KINDS = 200, LONGEST_MESSAGE = 1000, LINES_THAT_MATTER = 6;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"), TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    /** Names, numbers and ids that differ each time, although it is the same error. */
    private static final Pattern CHANGES = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F-]{27}|\\d+|'[^']*'|\"[^\"]*\"");
    /** The file is meant to be sent to somebody who can help, and they don't need to know where players live. */
    private static final Pattern ADDRESS = Pattern.compile("(?<![\\d.])\\d{1,3}(\\.\\d{1,3}){3}(?![\\d.])");

    /** Something that went wrong, with the lines that say where in the code it was. */
    record Problem(Instant time, String level, String from, String message, List<String> trace, String before) {}

    private static final class Kind {
        final Problem first;
        Instant last;
        int count;

        Kind(Problem first) {
            this.first = first;
        }
    }

    /** One kind of error, for the list in the game. */
    record Summary(Instant last, int count, String from, String message, String before) {}

    private final Instant started;
    private final ZoneId zone;
    private final Map<String, Kind> kinds = new LinkedHashMap<>();
    private int total, leftOut;

    ErrorReport(Instant started, ZoneId zone) {
        this.started = started;
        this.zone = zone;
    }

    synchronized void add(Problem problem) {
        String where = String.join("|", problem.trace().subList(0, Math.min(LINES_THAT_MATTER, problem.trace().size())));
        String key = CHANGES.matcher(shorten(problem.message()) + "|" + where).replaceAll("#");
        Kind kind = kinds.get(key);
        if (kind == null) {
            if (kinds.size() >= MOST_KINDS) {
                leftOut++;
                return;
            }
            kinds.put(key, kind = new Kind(problem));
        }
        kind.last = problem.time();
        kind.count++;
        total++;
    }

    synchronized int total() {
        return total;
    }

    synchronized int kinds() {
        return kinds.size();
    }

    synchronized List<Summary> newest(int most) {
        return kinds.values().stream().sorted(NEWEST_FIRST).limit(most)
            .map(kind -> new Summary(kind.last, kind.count, kind.first.from(), firstLine(shorten(kind.first.message())), kind.first.before())).toList();
    }

    private static final Comparator<Kind> NEWEST_FIRST = Comparator.<Kind, Instant>comparing(kind -> kind.last).reversed();

    synchronized String text() {
        StringBuilder text = new StringBuilder("Errors of this server, newest first. Saved by ServerManagement.\n"
            + "The server started at " + DAY.withZone(zone).format(started) + ". All times are " + zone + ".\n");
        if (leftOut > 0) text.append("There were ").append(leftOut).append(" more that didn't fit.\n");
        for (Kind kind : kinds.values().stream().sorted(NEWEST_FIRST).toList()) {
            Problem first = kind.first;
            text.append("\n==== ").append(kind.count == 1 ? "Once, at " + time(first.time()) : kind.count + " times, from " + time(first.time()) + " to " + time(kind.last)).append(" ====\n");
            text.append("From: ").append(first.from()).append('\n');
            if (!first.before().isEmpty()) text.append("Right before the first one: ").append(first.before()).append('\n');
            text.append('\n').append(first.level()).append(": ").append(shorten(first.message())).append('\n');
            for (String line : first.trace()) text.append(line).append('\n');
        }
        return ADDRESS.matcher(text).replaceAll("<ip>");
    }

    private String time(Instant time) {
        return TIME.withZone(zone).format(time);
    }

    private static String shorten(String message) {
        return message.length() > LONGEST_MESSAGE ? message.substring(0, LONGEST_MESSAGE) + "..." : message;
    }

    private static String firstLine(String message) {
        return message.lines().findFirst().orElse("");
    }

    /** Such as "JacksonsGaming typed /ss team, 7 seconds earlier". */
    static String typed(String who, String command, Duration ago) {
        long seconds = ago.toSeconds();
        return who + " typed " + command + ", " + (seconds < 1 ? "just then" : seconds == 1 ? "1 second earlier" : seconds + " seconds earlier");
    }
}
