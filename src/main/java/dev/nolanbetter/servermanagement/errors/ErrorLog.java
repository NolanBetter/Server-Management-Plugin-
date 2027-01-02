package dev.nolanbetter.servermanagement.errors;

import dev.nolanbetter.servermanagement.ServerManagement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.jspecify.annotations.Nullable;

/** Saves the errors of the whole server and all its plugins in the errors folder, in a file for each day and each start. */
public final class ErrorLog implements Listener {
    private static final int SAVE_EVERY = 5 * 20, KEEP_DAYS = 14;
    private static final int MOST_LINES = 30, MOST_CAUSES = 4;
    /** A command from longer ago than this has probably nothing to do with the error. */
    private static final Duration RIGHT_BEFORE = Duration.ofSeconds(15);
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm");
    private static final Pattern OUR_FILE = Pattern.compile("\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d\\.txt");
    /** Some plugins print an error line by line instead of logging it. This is how such a first line looks. */
    private static final Pattern PRINTED = Pattern.compile("(\\[STDERR] )?(Exception in thread .* )?([\\w$]+\\.)+[\\w$]*(Exception|Error|Throwable)(: .*)?");

    /** How Paper logs a command that went wrong, with everything that was typed. */
    private static final String BROKEN_COMMAND = "Command exception: ";

    private record Command(Instant time, String who, String text) {}

    /** An error that is still being printed line by line. */
    private record Printing(Instant time, String from, String message, String before, List<String> lines) {}

    private final ServerManagement plugin;
    private final Path folder;
    private final ZoneId zone = ZoneId.systemDefault();
    private final Listening listening = new Listening();
    private final Map<Long, Printing> printing = new ConcurrentHashMap<>();
    private volatile @Nullable Command lastCommand;
    private volatile ErrorReport report;
    private volatile Path file;
    private LocalDate day;
    private int saved;

    public ErrorLog(ServerManagement plugin) {
        this.plugin = plugin;
        folder = plugin.getDataFolder().toPath().resolve("errors");
        newFile();
    }

    private void newFile() {
        Instant now = Instant.now();
        day = LocalDate.ofInstant(now, zone);
        report = new ErrorReport(now, zone);
        file = folder.resolve(NAME.withZone(zone).format(now) + ".txt");
        saved = 0;
    }

    /** As early as possible, so it also gets the errors of plugins that start after this one. */
    public void listen() {
        listening.start();
        ((Logger) LogManager.getRootLogger()).addAppender(listening);
    }

    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::save, SAVE_EVERY, SAVE_EVERY);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, this::deleteOld);
    }

    public void stop() {
        ((Logger) LogManager.getRootLogger()).removeAppender(listening);
        listening.stop();
        save();
    }

    // ---- what was typed right before ----

    @EventHandler(priority = EventPriority.MONITOR)
    void onCommand(PlayerCommandPreprocessEvent event) {
        lastCommand = new Command(Instant.now(), event.getPlayer().getName(), Typed.shorten(event.getMessage()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void onCommand(ServerCommandEvent event) {
        lastCommand = new Command(Instant.now(), event.getSender().getName(), Typed.shorten(event.getCommand()));
    }

    private String rightBefore(Instant time) {
        Command command = lastCommand;
        if (command == null) return "";
        Duration ago = Duration.between(command.time(), time);
        return ago.compareTo(RIGHT_BEFORE) > 0 ? "" : ErrorReport.typed(command.who(), command.text(), ago);
    }

    // ---- listening to the console ----

    /** Gets everything that goes to the console, on whatever thread it comes from. Must never log something itself. */
    private final class Listening extends AbstractAppender {
        Listening() {
            super("ServerManagement errors", null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent event) {
            if (!event.getLevel().isMoreSpecificThan(Level.WARN)) return;
            String message = event.getMessage().getFormattedMessage();
            Throwable error = event.getThrown();
            if (message == null) message = "";
            if (error != null || event.getLevel().isMoreSpecificThan(Level.ERROR)) {
                if (message.startsWith(BROKEN_COMMAND)) message = BROKEN_COMMAND + Typed.shorten(message.substring(BROKEN_COMMAND.length()));
                Instant now = Instant.now();
                report.add(new ErrorReport.Problem(now, event.getLevel().name(), from(error, event.getLoggerName()), message, error == null ? List.of() : trace(error), rightBefore(now)));
            } else {
                printed(event.getThreadId(), event.getLoggerName(), message);
            }
        }
    }

    private void printed(long thread, String logger, String line) {
        Printing current = printing.get(thread);
        boolean belongs = line.startsWith("\tat ") || line.startsWith("\t... ") || line.startsWith("Caused by: ") || line.startsWith("\tSuppressed: ");
        if (current != null && belongs) {
            if (current.lines().size() < MOST_LINES) current.lines().add(line.replace("\t", "    "));
            return;
        }
        if (current != null) finish(thread, current);
        if (PRINTED.matcher(line).matches()) start(thread, logger, line);
    }

    private void start(long thread, String logger, String line) {
        Instant now = Instant.now();
        printing.put(thread, new Printing(now, logger, line, rightBefore(now), Collections.synchronizedList(new ArrayList<>())));
    }

    private void finish(long thread, Printing done) {
        if (!printing.remove(thread, done) || done.lines().isEmpty()) return;
        List<String> lines = List.of(done.lines().toArray(String[]::new));
        String from = lines.stream().filter(line -> line.contains(".jar//")).findFirst()
            .map(line -> line.substring(line.indexOf("at ") + 3, line.indexOf(".jar//") + 4)).orElse(from(null, done.from()));
        report.add(new ErrorReport.Problem(done.time(), "Printed", from, done.message(), lines, done.before()));
    }

    /** The first plugin in the trace is nearly always the one that did it. */
    private static String from(@Nullable Throwable error, String logger) {
        int causes = 0;
        for (Throwable cause = error; cause != null && causes++ < MOST_CAUSES; cause = cause.getCause()) {
            for (StackTraceElement line : cause.getStackTrace()) {
                String loader = line.getClassLoaderName();
                if (loader != null && loader.endsWith(".jar")) return loader;
            }
        }
        return logger.isEmpty() ? "the server" : logger.substring(logger.lastIndexOf('.') + 1);
    }

    private static List<String> trace(Throwable error) {
        List<String> lines = new ArrayList<>();
        int causes = 0;
        StackTraceElement[] above = {};
        for (Throwable cause = error; cause != null && causes++ < MOST_CAUSES; cause = cause.getCause()) {
            lines.add((causes == 1 ? "" : "Caused by: ") + cause);
            StackTraceElement[] where = cause.getStackTrace();
            int shown = Math.min(MOST_LINES, where.length - sameEnd(where, above));
            for (int i = 0; i < shown; i++) lines.add("    at " + where[i]);
            if (where.length > shown) lines.add("    ... " + (where.length - shown) + " more");
            above = where;
        }
        return List.copyOf(lines);
    }

    /** How many lines at the end are the same as in the error above it, so they don't have to be repeated. */
    private static int sameEnd(StackTraceElement[] where, StackTraceElement[] above) {
        int same = 0;
        while (same < where.length && same < above.length && where[where.length - 1 - same].equals(above[above.length - 1 - same])) same++;
        return same;
    }

    // ---- saving ----

    private synchronized void save() {
        Instant aMomentAgo = Instant.now().minusSeconds(1);
        printing.forEach((thread, current) -> {
            if (current.time().isBefore(aMomentAgo) || !listening.isStarted()) finish(thread, current);
        });
        int total = report.total();
        if (total != saved) {
            try {
                Files.createDirectories(folder);
                Files.writeString(file, report.text());
                saved = total;
            } catch (IOException e) {
                // Nothing to do about it. Logging this would only make another error to save.
            }
        }
        if (!LocalDate.now(zone).equals(day)) {
            newFile();
            deleteOld();
        }
    }

    private void deleteOld() {
        if (!Files.isDirectory(folder)) return;
        Instant oldest = Instant.now().minus(Duration.ofDays(KEEP_DAYS));
        try (Stream<Path> files = Files.list(folder)) {
            for (Path old : files.filter(path -> OUR_FILE.matcher(path.getFileName().toString()).matches()).toList()) {
                if (Files.getLastModifiedTime(old).toInstant().isBefore(oldest)) Files.delete(old);
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Could not delete old error files: " + e.getMessage());
        }
    }

    // ---- for the menu and the console ----

    /** Since the last start, or since midnight. */
    public int total() {
        return report.total();
    }

    public int kinds() {
        return report.kinds();
    }

    /** One kind of error, such as "95 times: Couldn't look up profile properties". */
    public record Line(Instant last, int count, String from, String message, String before) {}

    public List<Line> newest(int most) {
        return report.newest(most).stream().map(kind -> new Line(kind.last(), kind.count(), kind.from(), kind.message(), kind.before())).toList();
    }

    /** Where they are, from the folder of the server. */
    public String path() {
        return "plugins/" + plugin.getDataFolder().getName() + "/errors/" + file.getFileName();
    }
}
