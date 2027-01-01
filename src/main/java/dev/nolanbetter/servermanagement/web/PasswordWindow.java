package dev.nolanbetter.servermanagement.web;

import io.papermc.paper.connection.PlayerConfigurationConnection;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.jspecify.annotations.Nullable;

/** Asks for a password in a pop-up window, while somebody is connecting and isn't in any world yet. */
final class PasswordWindow implements Listener {
    static final int LONGEST = 64;
    private static final Key JOIN = Key.key("servermanagement", "password"), LEAVE = Key.key("servermanagement", "leave");
    private static final long PATIENCE = Duration.ofMinutes(3).toMillis();
    /** Everybody who is typing keeps a thread busy, so this stops somebody from using them all up. */
    private static final int MOST_AT_ONCE = 60;

    /** "again" is empty for a name that already has a password. */
    record Answer(String password, String again) {}

    private final Map<PlayerConfigurationConnection, CompletableFuture<Optional<Answer>>> waiting = new ConcurrentHashMap<>();

    /** Waits for the answer. Null if they leave, or take too long. */
    @Nullable Answer ask(PlayerConfigurationConnection connection, String name, boolean isNew, @Nullable String problem) {
        if (waiting.size() >= MOST_AT_ONCE) return null;
        CompletableFuture<Optional<Answer>> answer = new CompletableFuture<>();
        waiting.put(connection, answer);
        try {
            connection.getAudience().showDialog(window(name, isNew, problem));
            long until = System.currentTimeMillis() + PATIENCE;
            while (connection.isConnected() && System.currentTimeMillis() < until) {
                try {
                    return answer.get(1, TimeUnit.SECONDS).orElse(null);
                } catch (TimeoutException e) {
                    // Still typing.
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            throw new IllegalStateException(e);
        } finally {
            waiting.remove(connection);
        }
        return null;
    }

    @EventHandler
    void onClick(PlayerCustomClickEvent event) {
        if (!(event.getCommonConnection() instanceof PlayerConfigurationConnection connection)) return;
        CompletableFuture<Optional<Answer>> answer = waiting.get(connection);
        if (answer == null) return;
        if (event.getIdentifier().equals(LEAVE)) answer.complete(Optional.empty());
        if (!event.getIdentifier().equals(JOIN)) return;
        DialogResponseView typed = event.getDialogResponseView();
        answer.complete(typed == null ? Optional.empty() : Optional.of(new Answer(text(typed, "password"), text(typed, "again"))));
    }

    private static String text(DialogResponseView typed, String field) {
        String text = typed.getText(field);
        return text == null ? "" : text;
    }

    private static Dialog window(String name, boolean isNew, @Nullable String problem) {
        List<DialogBody> text = new ArrayList<>();
        if (problem != null) text.add(DialogBody.plainMessage(Component.text(problem, NamedTextColor.RED)));
        text.add(DialogBody.plainMessage(Component.text(isNew
            ? "This name is new here. Make up a password, so nobody else can play as you. Don't use one from another site."
            : "This name already has a password. If that's you, type it. If not, leave and pick another name.")));
        List<DialogInput> fields = new ArrayList<>();
        fields.add(field("password", "Password"));
        if (isNew) fields.add(field("again", "The same password again"));
        DialogBase base = DialogBase.builder(Component.text(name)).canCloseWithEscape(false).pause(false).body(text).inputs(fields).build();
        return Dialog.create(builder -> builder.empty().base(base).type(DialogType.confirmation(button("Join", JOIN), button("Leave", LEAVE))));
    }

    private static DialogInput field(String key, String label) {
        return DialogInput.text(key, Component.text(label)).width(220).maxLength(LONGEST).build();
    }

    private static ActionButton button(String label, Key key) {
        return ActionButton.builder(Component.text(label)).width(105).action(DialogAction.customClick(key, null)).build();
    }
}
