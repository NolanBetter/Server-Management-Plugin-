package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.Durations;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.time.Duration;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.Bukkit;
import org.jspecify.annotations.Nullable;

/** Pop-up windows for typing something, using Minecraft's own dialog screen. */
final class Prompt {
    private static final int NEWS_LENGTH = 400;

    private Prompt() {}

    static void text(MenuSession session, String title, String label, String current, int maxLength, Consumer<String> then) {
        ask(session, title, null, "Done", List.of(field("text", label, current, maxLength)), values -> then.accept(values.apply("text").strip()));
    }

    /** For the news, which can have a few lines. */
    static void lines(MenuSession session, String title, String label, String current, Consumer<String> then) {
        DialogInput input = DialogInput.text("text", Component.text(label)).width(300).initial(current).maxLength(NEWS_LENGTH)
            .multiline(TextDialogInput.MultilineOptions.create(8, 100)).build();
        ask(session, title, null, "Done", List.of(input), values -> then.accept(values.apply("text").strip()));
    }

    /** Asks for the name of something as proof that they mean it, together with one more thing. */
    static void confirm(MenuSession session, String title, @Nullable String help, String button, String extra, String current, BiConsumer<String, String> then) {
        ask(session, title, help, button, List.of(field("name", "World name", "", 24), field("extra", extra, current, 40)),
            values -> then.accept(values.apply("name").strip(), values.apply("extra").strip()));
    }

    static void playerName(MenuSession session, String title, Consumer<String> then) {
        ask(session, title, null, "Done",
            List.of(field("name", "Player name", "", 40)),
            values -> {
                String name = values.apply("name").strip();
                if (!name.isEmpty()) then.accept(name);
            });
    }

    static void reason(MenuSession session, String title, String button, Consumer<String> then) {
        ask(session, title, null, button, List.of(field("reason", "Reason (optional)", "", 200)),
            values -> then.accept(values.apply("reason").strip()));
    }

    /** Asks for a ban time and reason. The time is null for a ban that never ends. */
    static void ban(MenuSession session, String title, String button, @Nullable Duration left, String reason, BiConsumer<@Nullable Duration, String> then) {
        String time = left == null ? "forever" : Durations.format(left);
        ask(session, title, "Time looks like 1h, 7d or 30d. Type \"forever\" for a permanent ban.", button,
            List.of(field("time", "Time", time, 20), field("reason", "Reason (optional)", reason, 200)),
            values -> {
                String typed = values.apply("time");
                // Only changing the reason shouldn't round the time off.
                Duration duration = typed.equals(time) ? left : Durations.parse(typed);
                if (duration == null && !Durations.isForever(typed)) {
                    session.toast(new dev.nolanbetter.servermanagement.PlayerService.Outcome(false, "\"" + typed + "\" is not a time. Try 1h, 7d or forever."));
                    return;
                }
                then.accept(duration, values.apply("reason").strip());
            });
    }

    private static DialogInput field(String key, String label, String initial, int maxLength) {
        return DialogInput.text(key, Component.text(label)).width(220).initial(initial).maxLength(Math.max(maxLength, initial.length())).build();
    }

    private static void ask(MenuSession session, String title, @Nullable String help, String confirm, List<DialogInput> fields,
                            Consumer<java.util.function.Function<String, String>> then) {
        ActionButton yes = ActionButton.builder(Component.text(confirm)).width(105)
            .action(DialogAction.customClick((response, audience) -> Bukkit.getScheduler().runTask(session.plugin, () -> {
                if (session.isClosed()) return;
                session.popupOpened(); // it is only just closing
                then.accept(key -> {
                    String text = response.getText(key);
                    return text == null ? "" : text;
                });
                session.redraw();
            }), ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(10)).build()))
            .build();
        ActionButton no = ActionButton.builder(Component.text("Cancel")).width(105).build();
        DialogBase base = DialogBase.builder(Component.text(title)).pause(false)
            .body(help == null ? List.of() : List.of(DialogBody.plainMessage(Component.text(help))))
            .inputs(fields).build();
        session.popupOpened();
        session.player.showDialog(Dialog.create(builder -> builder.empty().base(base).type(DialogType.confirmation(yes, no))));
    }
}
