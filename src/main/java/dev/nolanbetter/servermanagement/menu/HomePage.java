package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.PlayerService.Person;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import dev.nolanbetter.servermanagement.world.WorldService;
import java.time.Duration;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;

/** What everybody sees first: their last worlds, news, who is online and where. */
final class HomePage implements Page {
    private static final int CARDS = 3;
    private static final float CARD_WIDTH = 122, CARD_HEIGHT = 92;

    private final ScrollList online = new ScrollList();

    @Override
    public void draw(Ui ui, MenuSession session) {
        ui.panel(36, 50, 568, 276);
        ui.rectangle(3, 424, 58, 1, 260, Ui.LINE);
        ui.rectangle(3, 42, 176, 376, 1, Ui.LINE);
        ui.rectangle(3, 292, 184, 1, 134, Ui.LINE);
        ui.rectangle(3, 431, 220, 167, 1, Ui.LINE);
        drawLastPlayed(ui, session, 44, 60);
        drawNews(ui, session, 44, 185);
        drawStats(ui, session.player, 300, 185);
        drawOnline(ui, session, 431, 60);
        drawPopular(ui, session, 431, 228);
    }

    private static void drawLastPlayed(Ui ui, MenuSession session, float x, float y) {
        List<WorldInfo> played = session.plugin.worlds().states().lastPlayed(session.player.getUniqueId());
        ui.heading(4, x + 2, y, "Last played");
        ui.button(x + 292, y - 5, 84, 17, "All Worlds...", () -> session.openTab(1));
        if (played.isEmpty()) {
            ui.text(4, x + 188, y + 50, 1, Align.CENTER, "You haven't played in any world yet.", Ui.WHITE);
            ui.text(4, x + 188, y + 64, 1, Align.CENTER, session.plugin.worlds().mayEverMake(session.player) ? "Join one, or make your own under My Worlds." : "Join one under Worlds.", Ui.DIM);
            return;
        }
        for (int i = 0; i < Math.min(CARDS, played.size()); i++) card(ui, session, x + i * (CARD_WIDTH + 5), y + 17, played.get(i));
    }

    private static void card(Ui ui, MenuSession session, float x, float y, WorldInfo info) {
        ui.rectangle(3, x, y, CARD_WIDTH, CARD_HEIGHT, ui.hovering(x, y, CARD_WIDTH, 62) ? 0xFFFFFFFF : 0xFF101010);
        ui.rectangle(4, x + 1, y + 1, CARD_WIDTH - 2, CARD_HEIGHT - 2, 0xFF1E1E1E);
        WorldsPage.photo(ui, session, x + 1, y + 1, info, 30, 15, 4);
        ui.clickable(x, y, CARD_WIDTH, 62, () -> session.open(new WorldPage(info)));
        int there = session.plugin.worlds().playersIn(info).size();
        ui.text(6, x + 5, y + 66, FontWidth.fit(info.title, 70), Ui.WHITE);
        ui.text(6, x + 5, y + 78, 0.75f, Align.LEFT, WorldsPage.people(info, there), there == 0 ? Ui.DIM : Ui.GOOD);
        boolean open = session.plugin.worlds().mayJoin(session.player, info);
        ui.button(x + CARD_WIDTH - 45, y + 68, 41, 17, open ? "Join" : "Closed", open ? Ui.GOOD : Ui.DIM, false, () -> WorldsPage.join(session, info));
    }

    private static void drawNews(Ui ui, MenuSession session, float x, float y) {
        String news = session.plugin.news();
        boolean owner = session.plugin.rules().isOwner(session.player.getUniqueId());
        ui.heading(4, x + 2, y, "News");
        if (news.isBlank()) {
            ui.text(4, x + 2, y + 18, owner ? "Write something here in /admin > Settings." : "No news right now.", Ui.DIM);
            return;
        }
        float line = y + 18;
        for (String text : Pages.wrap(news, 236)) {
            if (line > 312) return;
            ui.text(4, x + 2, line, text, Ui.WHITE);
            line += 11;
        }
    }

    private static void drawStats(Ui ui, Player player, float x, float y) {
        ui.heading(4, x, y, "You");
        Duration played = Duration.ofSeconds(player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20);
        y += 18;
        y = stat(ui, x, y, "Played", played.toHours() > 0 ? played.toHours() + "h " + played.toMinutesPart() + "m" : played.toMinutes() + "m");
        y = stat(ui, x, y, "Deaths", String.valueOf(player.getStatistic(Statistic.DEATHS)));
        y = stat(ui, x, y, "Player kills", String.valueOf(player.getStatistic(Statistic.PLAYER_KILLS)));
        stat(ui, x, y, "Mob kills", String.valueOf(player.getStatistic(Statistic.MOB_KILLS)));
    }

    private static float stat(Ui ui, float x, float y, String name, String value) {
        ui.text(4, x, y, name, Ui.DIM);
        ui.text(4, x + 117, y, 1, Align.RIGHT, value, Ui.WHITE);
        return y + 13;
    }

    private void drawOnline(Ui ui, MenuSession session, float x, float y) {
        WorldService worlds = session.plugin.worlds();
        List<Person> people = session.plugin.players().online();
        ui.heading(4, x, y, "Online (" + people.size() + ")");
        online.draw(ui, x, y + 16, 167, 23, 6, people, (person, at) -> {
            Player player = Bukkit.getPlayer(person.id());
            if (player == null) return;
            WorldInfo info = worlds.of(player.getWorld());
            if (ui.hovering(x, at, 160, 21)) ui.rectangle(3, x, at, 160, 21, 0xFF3A3A3A);
            ui.head(4, x + 3, at + 3, 15, person.id(), person.name());
            ui.text(4, x + 24, at + 2, FontWidth.fit(person.name(), 132), Ui.WHITE);
            ui.text(4, x + 24, at + 12, 0.75f, Align.LEFT, FontWidth.fit(info.title, 170), Ui.DIM);
            ui.clickable(x, at, 160, 21, () -> session.open(new WorldPage(info)));
        });
    }

    private static void drawPopular(Ui ui, MenuSession session, float x, float y) {
        WorldService worlds = session.plugin.worlds();
        ui.heading(4, x, y, "Popular right now");
        y += 16;
        for (WorldInfo info : worlds.popular().stream().limit(3).toList()) {
            ui.text(4, x, y + 1, FontWidth.fit(info.title, 108), Ui.WHITE);
            ui.text(4, x, y + 11, 0.75f, Align.LEFT, WorldsPage.people(info, worlds.playersIn(info).size()), Ui.GOOD);
            boolean here = worlds.of(session.player.getWorld()) == info, open = worlds.mayJoin(session.player, info);
            if (here) ui.text(4, x + 163, y + 5, 1, Align.RIGHT, "You're here", Ui.DIM);
            else ui.button(x + 119, y, 44, 17, open ? "Join" : "Closed", open ? Ui.GOOD : Ui.DIM, false, () -> WorldsPage.join(session, info));
            y += 24;
        }
    }
}
