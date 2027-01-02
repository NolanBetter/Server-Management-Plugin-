package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.errors.ErrorLog;
import dev.nolanbetter.servermanagement.lag.Crowd;
import dev.nolanbetter.servermanagement.lag.LagService;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/** How hard the server has to work, what to clean up, and the limits that keep it running. */
final class LagPage implements Page {
    private static final int PLACES = 7, MOST_BOTS = 500, BOT_STEP = 10;
    private static final double GOOD = 35, LIMIT = 50;

    /** Cleaning up can't be undone, so it needs a second click. */
    private @Nullable String confirm;

    @Override
    public void draw(Ui ui, MenuSession session) {
        ui.panel(36, 50, 568, 236);
        ui.rectangle(3, 227, 64, 1, 214, Ui.LINE);
        ui.rectangle(3, 412, 64, 1, 214, Ui.LINE);
        LagService lag = session.plugin.lag();
        drawNow(ui, lag, 48);
        drawErrors(ui, session.plugin.errors(), 48);
        drawCleaning(ui, session, lag, 236);
        drawLimits(ui, session, lag, 421);
    }

    private static void drawNow(Ui ui, LagService lag, float x) {
        ui.heading(4, x, 64, "Right Now");
        double tick = lag.tickMilliseconds();
        ui.text(4, x, 81, String.format(Locale.ROOT, "%.0f of 50 ms", tick), tick < GOOD ? Ui.GOOD : tick < LIMIT ? Ui.WHITE : Ui.BAD);
        ui.text(4, x, 93, 0.75f, Align.LEFT, tick < LIMIT ? "How full the server is. Over 50 is lag." : "Too much to do, so everything is slow.", Ui.DIM);
        ui.text(4, x, 103, 0.75f, Align.LEFT, lag.isDistanceLowered() ? "Everybody sees less far until it is calm." : lag.bots() + " Fight Bots", Ui.DIM);

        ui.text(4, x, 120, "Fullest Places", Ui.WHITE);
        List<String> places = lag.fullest(PLACES);
        if (places.isEmpty()) ui.text(4, x, 134, 0.75f, Align.LEFT, "Nothing is piling up anywhere.", Ui.DIM);
        for (int i = 0; i < places.size(); i++) ui.text(4, x, 134 + i * 12, 0.75f, Align.LEFT, FontWidth.fit(places.get(i), 228), Ui.DIM);
    }

    private static void drawErrors(Ui ui, ErrorLog errors, float x) {
        int total = errors.total();
        ui.text(4, x, 232, "Errors Today", Ui.WHITE);
        ui.text(4, x, 246, 0.75f, Align.LEFT, total == 0 ? "None." : total + " of " + errors.kinds() + (errors.kinds() == 1 ? " kind." : " kinds.")
            + " Type /sm errors to see them.", total == 0 ? Ui.GOOD : Ui.DIM);
        if (total > 0) ui.text(4, x, 256, 0.75f, Align.LEFT, "All saved in the errors folder.", Ui.DIM);
    }

    private void drawCleaning(Ui ui, MenuSession session, LagService lag, float x) {
        ui.heading(4, x, 64, "Remove All");
        String by = session.player.getName();
        Map<Crowd, Integer> totals = lag.totals();
        float y = 80;
        y = clean(ui, session, x, y, "Armor Stands", count(totals, Crowd.ARMOR_STANDS), () -> lag.clear(List.of(Crowd.ARMOR_STANDS), by));
        y = clean(ui, session, x, y, "Minecarts and Boats", count(totals, Crowd.MINECARTS, Crowd.BOATS), () -> lag.clear(List.of(Crowd.MINECARTS, Crowd.BOATS), by));
        y = clean(ui, session, x, y, "Items and Arrows", count(totals, Crowd.ITEMS, Crowd.PROJECTILES), () -> lag.clear(List.of(Crowd.ITEMS, Crowd.PROJECTILES), by));
        y = clean(ui, session, x, y, "Mobs", count(totals, Crowd.MOBS), () -> lag.clear(List.of(Crowd.MOBS), by));
        if (lag.hasFightBot()) y = clean(ui, session, x, y, "Fight Bots", lag.bots(), () -> lag.clearBots(by));
        ui.text(4, x, y + 4, 0.75f, Align.LEFT, "In every world. Pets, villagers and mobs", Ui.DIM);
        ui.text(4, x, y + 13, 0.75f, Align.LEFT, "with a name stay.", Ui.DIM);
    }

    private static long count(Map<Crowd, Integer> totals, Crowd... kinds) {
        long count = 0;
        for (Crowd kind : kinds) count += totals.getOrDefault(kind, 0);
        return count;
    }

    private float clean(Ui ui, MenuSession session, float x, float y, String what, long count, Supplier<Outcome> clean) {
        boolean sure = what.equals(confirm);
        ui.button(x, y, Controls.WIDTH, 17, sure ? "Sure? Click Again" : what + " (" + count + ")", () -> {
            confirm = sure ? null : what;
            if (sure) session.toast(clean.get());
        });
        return y + 22;
    }

    private static void drawLimits(Ui ui, MenuSession session, LagService lag, float x) {
        ui.heading(4, x, 64, "Limits");
        String by = session.player.getName();
        ui.button(x, 80, Controls.WIDTH, 17, "Entity Limits: " + lag.limits().title(), () -> {
            lag.setLimits(lag.limits().next(), by);
            session.redraw();
        });
        ui.text(4, x, 101, 0.75f, Align.LEFT, lag.limits().perChunk(Crowd.ARMOR_STANDS) == Integer.MAX_VALUE ? "Anybody can crash the server now."
            : lag.limits().perChunk(Crowd.ARMOR_STANDS) + " armor stands, " + lag.limits().perChunk(Crowd.MINECARTS) + " minecarts per chunk...", Ui.DIM);
        Controls.toggle(ui, x, 114, "Stop Lag Machines", lag.stopsMachines(), on -> {
            lag.setStopsMachines(on, by);
            session.redraw();
        });
        ui.text(4, x, 135, 0.75f, Align.LEFT, "Pauses pistons and redstone that lag.", Ui.DIM);
        Controls.toggle(ui, x, 148, "Smart View Distance", lag.isSmart(), on -> {
            lag.setSmart(on, by);
            session.redraw();
        });
        ui.text(4, x, 169, 0.75f, Align.LEFT, "Everybody sees less far while it lags.", Ui.DIM);
        Controls.slider(ui, session, x, 182, "Friends' Worlds: " + lag.friendWorldDistance() + " chunks", lag.friendWorldDistance(), LagService.NEAREST, LagService.FARTHEST, 1, chunks -> {
            lag.setFriendWorldDistance(chunks, by);
            session.redraw();
        });
        ui.text(4, x, 203, 0.75f, Align.LEFT, "How far you can see in them.", Ui.DIM);
        if (!lag.hasFightBot()) return;
        int bots = lag.mostBots();
        // All the way to the right is no limit at all.
        Controls.slider(ui, session, x, 216, "Most Fight Bots: " + (bots == 0 ? "No Limit" : bots), bots == 0 ? MOST_BOTS + BOT_STEP : bots, BOT_STEP, MOST_BOTS + BOT_STEP, BOT_STEP,
            most -> session.toast(lag.setMostBots(most > MOST_BOTS ? 0 : most, by)));
        ui.text(4, x, 237, 0.75f, Align.LEFT, "All of them together.", Ui.DIM);
        Boolean comeBack = lag.botsComeBack();
        if (comeBack == null) return;
        Controls.toggle(ui, x, 248, "Bots Come Back", comeBack, on -> session.toast(lag.setBotsComeBack(on, by)));
        ui.text(4, x, 269, 0.75f, Align.LEFT, "After a restart of the server.", Ui.DIM);
    }
}
