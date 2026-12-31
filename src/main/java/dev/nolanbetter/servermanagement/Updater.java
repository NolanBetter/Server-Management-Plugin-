package dev.nolanbetter.servermanagement;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.function.Consumer;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jspecify.annotations.Nullable;

/**
 * Gets new versions from the GitHub releases page. The new jar goes into the server's update
 * folder, and the server swaps it in by itself the next time it starts.
 */
public final class Updater {
    private static final String RELEASES = "https://github.com/NolanBetter/Server-Management-Plugin-/releases/latest/download/";
    private static final Pattern PLUGIN_NAME = Pattern.compile("(?m)^name: *ServerManagement *$");

    private final ServerManagement plugin;
    private final Path runningJar;
    private final String releases = System.getProperty("servermanagement.releases", RELEASES);
    private final HttpClient http = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(15))
        .build();

    private volatile boolean busy;
    private String status = "Not checked yet";
    private @Nullable String installed;
    private @Nullable String lastLogged;
    private int emptySeconds;

    Updater(ServerManagement plugin, File runningJar) {
        this.plugin = plugin;
        this.runningJar = runningJar.toPath();
    }

    void start() {
        long minutes = Math.max(5, plugin.getConfig().getLong("updates.check-every-minutes", 30));
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (plugin.getConfig().getBoolean("updates.auto", true)) check(true, this::logOnce);
        }, 20 * 10, 20 * 60 * minutes);
        Bukkit.getScheduler().runTaskTimer(plugin, this::restartIfEmpty, 20, 20);
    }

    void stop() {
        http.shutdownNow();
    }

    public String version() {
        return plugin.getPluginMeta().getVersion();
    }

    public String status() {
        return status;
    }

    /** The version that is downloaded and waiting for a restart, if any. */
    public @Nullable String waitingVersion() {
        return installed;
    }

    /** Looks for a new version, and downloads it when install is true. The answer comes back on the main thread. */
    public void check(boolean install, Consumer<String> answer) {
        if (busy) {
            answer.accept("Already checking for updates.");
            return;
        }
        busy = true;
        String already = installed;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String found = null;
            String message;
            try {
                JsonObject latest = JsonParser.parseString(new String(get("version.json"))).getAsJsonObject();
                String version = latest.get("version").getAsString();
                String minecraft = latest.get("minecraft").getAsString();
                if (!Version.isNewer(version, already != null ? already : version())) {
                    message = already != null ? "Version " + already + " is ready. Restart the server to finish." : "Up to date (" + version() + ")";
                } else if (Version.isNewer(minecraft, Bukkit.getMinecraftVersion())) {
                    message = "Version " + version + " needs Minecraft " + minecraft + ", so it was skipped";
                } else if (!install) {
                    message = "Version " + version + " is available";
                } else {
                    install(latest.get("sha256").getAsString());
                    found = version;
                    message = "Version " + version + " is ready. Restart the server to finish.";
                }
            } catch (NotFound e) {
                message = "No release on GitHub yet";
            } catch (IOException | RuntimeException e) {
                message = "Update check failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            } catch (InterruptedException e) {
                return;
            } finally {
                busy = false;
            }
            finish(message, found, answer);
        });
    }

    private void finish(String message, @Nullable String newVersion, Consumer<String> answer) {
        if (!plugin.isEnabled()) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            status = message;
            if (newVersion != null) {
                installed = newVersion;
                plugin.activity().add("Updater", "downloaded version " + newVersion, false);
                plugin.tellOwners(Text.good("ServerManagement " + newVersion + " is downloaded. It switches on at the next restart."));
            }
            answer.accept(message);
        });
    }

    private void install(String expectedHash) throws IOException, InterruptedException {
        byte[] jar = get("ServerManagement.jar");
        if (!sha256(jar).equalsIgnoreCase(expectedHash)) throw new IOException("the download was damaged, trying again later");
        Path folder = Bukkit.getUpdateFolderFile().toPath();
        Files.createDirectories(folder);
        Path download = folder.resolve(runningJar.getFileName() + ".download");
        try {
            Files.write(download, jar);
            requireThisPlugin(download);
            Files.move(download, folder.resolve(runningJar.getFileName()), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(download);
        }
    }

    private static void requireThisPlugin(Path jar) throws IOException {
        try (JarFile file = new JarFile(jar.toFile())) {
            var description = file.getEntry("plugin.yml");
            if (description == null) throw new IOException("the download is not a plugin");
            Matcher name = PLUGIN_NAME.matcher(new String(file.getInputStream(description).readAllBytes()));
            if (!name.find()) throw new IOException("the download is a different plugin");
        }
    }

    private static final class NotFound extends IOException {}

    /** Automatic checks only write to the log when there is something new to say. */
    private void logOnce(String message) {
        if (message.equals(lastLogged) || message.startsWith("Up to date")) return;
        lastLogged = message;
        plugin.getLogger().info(message);
    }

    private byte[] get(String file) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(releases + file))
            .timeout(Duration.ofSeconds(60)).header("User-Agent", "ServerManagement/" + version()).build();
        HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() == 404) throw new NotFound();
        if (response.statusCode() != 200) throw new IOException("GitHub answered with error " + response.statusCode());
        return response.body();
    }

    static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- restarting to finish an update ----

    /** Without a restart script, "restart" would just switch the server off. */
    public boolean canRestart() {
        String script = YamlConfiguration.loadConfiguration(new File("spigot.yml")).getString("settings.restart-script", "");
        return !script.isBlank() && new File(script.split(" ")[0]).isFile();
    }

    private void restartIfEmpty() {
        boolean restart = installed != null && Bukkit.getOnlinePlayers().isEmpty()
            && plugin.getConfig().getBoolean("updates.restart-when-empty") && canRestart();
        emptySeconds = restart ? emptySeconds + 1 : 0;
        if (emptySeconds >= 60) {
            emptySeconds = 0;
            plugin.getLogger().info("Nobody is online, restarting to finish the update to " + installed + ".");
            Bukkit.restart();
        }
    }
}
