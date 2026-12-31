package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import dev.nolanbetter.servermanagement.world.SpawnPhotos;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import dev.nolanbetter.servermanagement.world.WorldService;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import org.bukkit.entity.Player;

/** All worlds as cards with a photo of their spawn. */
final class WorldsPage implements Page {
    enum Show { ALL, MINE, MANAGE }

    private static final int COLUMNS = 3, ROWS = 2;
    private static final float CARD_WIDTH = 180, CARD_HEIGHT = 119;
    private static final List<Integer> SIZES = List.of(1_000, 2_500, 5_000, 10_000, 20_000, 50_000);

    private final Show show;
    private int firstRow;

    WorldsPage(Show show) {
        this.show = show;
    }

    @Override
    public void draw(Ui ui, MenuSession session) {
        WorldService worlds = session.plugin.worlds();
        ui.panel(36, 50, 568, 276);
        drawHeader(ui, session, worlds);

        List<WorldInfo> list = worlds.list(session.player);
        if (show == Show.MINE) {
            list.removeIf(info -> !info.madeBy(session.player.getUniqueId()));
            if (list.isEmpty()) {
                ui.text(4, 320, 170, 1, Align.CENTER, "You don't have a world yet.", Ui.WHITE);
                ui.text(4, 320, 184, 1, Align.CENTER, "Make one and pick who can join it.", Ui.DIM);
            }
        }
        int rows = (list.size() + COLUMNS - 1) / COLUMNS;
        int lastRow = Math.max(0, rows - ROWS);
        firstRow = Math.clamp(firstRow, 0, lastRow);
        for (int i = 0; i < COLUMNS * ROWS && firstRow * COLUMNS + i < list.size(); i++) {
            card(ui, session, 43 + i % COLUMNS * (CARD_WIDTH + 5), 78 + i / COLUMNS * (CARD_HEIGHT + 4), list.get(firstRow * COLUMNS + i));
        }
        ui.scrollable(36, 76, 568, 250, by -> firstRow = Math.clamp(firstRow + by, 0, lastRow));
        ui.scrollbar(597, 78, 2 * CARD_HEIGHT + 4, firstRow, ROWS, rows);
    }

    private void drawHeader(Ui ui, MenuSession session, WorldService worlds) {
        if (show == Show.MANAGE) {
            boolean on = worlds.creatingAllowed();
            ui.heading(4, 48, 61, "Worlds");
            ui.button(178, 56, 148, 17, "Friends Can Create: " + (on ? "ON" : "OFF"), on ? Ui.GOOD : Ui.WHITE, false,
                () -> set(session, "worlds.friends-can-create", !on));
            ui.button(330, 56, 98, 17, "Worlds Each: " + worlds.limit(), () -> set(session, "worlds.per-player", worlds.limit() % 10 + 1));
            ui.button(432, 56, 160, 17, "World Size: " + NumberFormat.getIntegerInstance(Locale.US).format(worlds.borderSize()), () -> {
                int next = SIZES.stream().filter(size -> size > worlds.borderSize()).findFirst().orElse(SIZES.getFirst());
                set(session, "worlds.size", next);
                worlds.applyBorders();
            });
            return;
        }
        ui.heading(4, 48, 61, show == Show.MINE ? "My worlds" : "Pick a world");
        if (show == Show.MINE && !session.plugin.rules().isOwner(session.player.getUniqueId())) {
            ui.text(4, 480, 61, 1, Align.RIGHT, worlds.madeBy(session.player.getUniqueId()).size() + " of " + worlds.limit(), Ui.DIM);
        }
        ui.button(490, 56, 102, 17, "Make A World...", () -> {
            String problem = worlds.whyNoNewWorld(session.player);
            if (problem != null) session.toast(new Outcome(false, problem));
            else session.open(new CreateWorldPage());
        });
    }

    private static void card(Ui ui, MenuSession session, float x, float y, WorldInfo info) {
        WorldService worlds = session.plugin.worlds();
        boolean open = worlds.mayJoin(session.player, info);
        boolean overPhoto = ui.hovering(x, y, CARD_WIDTH, 92);
        ui.rectangle(3, x, y, CARD_WIDTH, CARD_HEIGHT, overPhoto ? 0xFFFFFFFF : 0xFF101010);
        ui.rectangle(4, x + 1, y + 1, CARD_WIDTH - 2, CARD_HEIGHT - 2, 0xFF1E1E1E);
        photo(ui, session, x + 2, y + 2, info, 44, 22, 4);
        ui.clickable(x, y, CARD_WIDTH, 92, () -> session.open(new WorldPage(info)));

        ui.text(6, x + 6, y + 95, FontWidth.fit(info.title, 118), Ui.WHITE);
        List<Player> there = worlds.playersIn(info);
        String people = people(info, there.size());
        ui.text(6, x + 6, y + 107, 0.75f, Align.LEFT, FontWidth.fit(info.isFriendWorld() ? people + ", by " + info.creator.name() : people, 158),
            there.isEmpty() ? Ui.DIM : Ui.GOOD);
        ui.button(x + CARD_WIDTH - 52, y + 97, 48, 17, open ? "Join" : "Closed", open ? Ui.GOOD : Ui.DIM, false, () -> join(session, info));
    }

    /** "3 here", or with the most that fit in. */
    static String people(WorldInfo info, int there) {
        return there == 0 ? "Nobody here" : there + (info.maxPlayers > 0 ? " of " + info.maxPlayers : "") + " here";
    }

    /** The photo, or a dark box while there is none. */
    static void photo(Ui ui, MenuSession session, float x, float y, WorldInfo info, int width, int height, float pixel) {
        WorldService worlds = session.plugin.worlds();
        worlds.photoIfMissing(info);
        SpawnPhotos.Photo photo = worlds.photos().get(info, width, height);
        if (photo != null) {
            ui.photo(6, x, y, pixel, photo);
            return;
        }
        ui.rectangle(5, x, y, width * pixel, height * pixel, 0xFF2A2F36);
        ui.text(6, x + width * pixel / 2, y + height * pixel / 2 - 4, 1, Align.CENTER,
            worlds.photos().isBusy(info) ? "Taking a photo..." : "No photo yet", Ui.DIM);
    }

    static void join(MenuSession session, WorldInfo info) {
        WorldService worlds = session.plugin.worlds();
        Player player = session.player;
        String problem = worlds.whyNotJoin(player, info);
        if (problem != null) {
            session.toast(new Outcome(false, problem));
            return;
        }
        session.plugin.menu().close(player);
        worlds.join(player, info, outcome -> player.sendActionBar(
            net.kyori.adventure.text.Component.text(outcome.message(), outcome.ok() ? Ui.GOOD : Ui.BAD)));
    }

    private static void set(MenuSession session, String key, Object value) {
        session.settings().set(key, value);
        session.plugin.saveConfig();
    }
}
