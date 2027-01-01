package dev.nolanbetter.servermanagement.bedrock;

import dev.nolanbetter.servermanagement.PlayerService.Person;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.geysermc.cumulus.form.util.FormBuilder;
import org.geysermc.floodgate.api.FloodgateApi;
import org.jspecify.annotations.Nullable;

/** Everything about players who join from Bedrock through Geyser and Floodgate. Only used when Floodgate is there. */
public final class Bedrock {
    private static final int NAME_LENGTH = 16;

    private final FloodgateApi floodgate = FloodgateApi.getInstance();

    private Bedrock() {}

    /** Null when Floodgate isn't installed. */
    public static @Nullable Bedrock find() {
        if (!Bukkit.getPluginManager().isPluginEnabled("floodgate")) return null;
        try {
            return new Bedrock();
        } catch (LinkageError | RuntimeException e) {
            return null;
        }
    }

    public boolean isPlaying(UUID player) {
        return floodgate.isFloodgatePlayer(player);
    }

    /** Also works before they are in the game. */
    public boolean isAccount(UUID player) {
        return floodgate.isFloodgateId(player) || floodgate.isFloodgatePlayer(player);
    }

    /** What Floodgate puts in front of Bedrock names, such as "Bed-". */
    public String prefix() {
        return floodgate.getPlayerPrefix();
    }

    public boolean isBedrockName(String name) {
        return !prefix().isEmpty() && name.regionMatches(true, 0, prefix(), 0, prefix().length());
    }

    /** Looks up a Bedrock account that may never have joined. The answer is null if there is none with that name. */
    public CompletableFuture<@Nullable Person> lookUp(String name) {
        String gamertag = name.substring(prefix().length());
        // Floodgate replaces spaces and cuts long names, so do the same to match how they will show up.
        String shown = (prefix() + gamertag).replace(' ', '_');
        String cut = shown.substring(0, Math.min(shown.length(), NAME_LENGTH));
        return floodgate.getUuidFor(gamertag.replace('_', ' ')).handle((id, error) -> id == null ? null : new Person(id, cut));
    }

    void send(UUID player, FormBuilder<?, ?, ?> form) {
        floodgate.sendForm(player, form);
    }
}
