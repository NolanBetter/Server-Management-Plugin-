package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.ActivityLog.Entry;
import dev.nolanbetter.servermanagement.Durations;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** What friends tried and what was changed. */
final class ActivityPage implements Page {
    private enum Filter { ALL, BLOCKED, CHANGED }

    private Filter filter = Filter.ALL;
    private ScrollList list = new ScrollList();

    @Override
    public void draw(Ui ui, MenuSession session) {
        ui.panel(36, 50, 568, 276);
        ui.heading(4, 48, 61, "Activity");
        String[] titles = {"All", "Blocked", "Changes"};
        for (Filter each : Filter.values()) {
            ui.button(386 + each.ordinal() * 70, 56, 66, 17, titles[each.ordinal()], Ui.WHITE, each == filter, () -> {
                filter = each;
                list = new ScrollList();
            });
        }
        ui.rectangle(3, 42, 78, 556, 1, Ui.LINE);

        List<Entry> entries = session.plugin.activity().entries().stream()
            .filter(entry -> filter == Filter.ALL || entry.blocked() == (filter == Filter.BLOCKED)).toList();
        if (entries.isEmpty()) ui.text(4, 320, 190, 1, Align.CENTER, "Nothing here yet", Ui.DIM);
        list.draw(ui, 42, 83, 556, 16, 14, entries, (entry, y) -> {
            ui.text(4, 86, y + 4, 1, Align.RIGHT, Durations.format(Duration.between(entry.time(), Instant.now())), Ui.DIM);
            ui.rectangle(4, 94, y + 3, 3, 9, entry.blocked() ? 0xFFE05252 : 0xFF58B858);
            ui.text(4, 104, y + 4, FontWidth.fit(entry.who(), 100), Ui.WHITE);
            ui.text(4, 212, y + 4, FontWidth.fit(entry.what(), 374), Ui.DIM);
        });
    }
}
