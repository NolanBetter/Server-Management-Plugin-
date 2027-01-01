package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.Durations;
import dev.nolanbetter.servermanagement.PlayerService;
import dev.nolanbetter.servermanagement.PlayerService.Ban;
import dev.nolanbetter.servermanagement.PlayerService.IpBan;
import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.PlayerService.Person;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import dev.nolanbetter.servermanagement.world.WorldService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.jspecify.annotations.Nullable;

/** Online, whitelisted, op and banned players, with everything you can do to them. */
final class PlayersPage implements Page {
    private enum Tab { ONLINE, WHITELIST, OP, BANNED }

    /** One line in the list. An IP ban has an address instead of a player. */
    private record Line(@Nullable Person person, @Nullable String address, String detail, boolean online) {}

    private Tab tab = Tab.ONLINE;
    private ScrollList list = new ScrollList();
    private String search = "";
    private @Nullable Person selected;
    private @Nullable String selectedIp;
    /** Giving op needs a second click. */
    private @Nullable UUID confirmOp;

    @Override
    public void draw(Ui ui, MenuSession session) {
        ui.panel(36, 50, 568, 276);
        ui.rectangle(3, 172, 53, 1, 270, Ui.LINE);
        ui.rectangle(3, 452, 53, 1, 270, Ui.LINE);
        drawServer(ui, session);
        drawList(ui, session);
        drawDetails(ui, session);
    }

    // ---- left: the whole server ----

    private void drawServer(Ui ui, MenuSession session) {
        PlayerService players = session.plugin.players();
        String by = session.player.getName();
        ui.heading(4, 48, 61, "Server");
        ui.text(4, 48, 76, players.online().size() + " online", Ui.DIM);
        ui.rectangle(3, 42, 90, 126, 1, Ui.LINE);

        boolean on = Bukkit.hasWhitelist();
        ui.button(48, 98, 116, 17, on ? "Whitelist: ON" : "Whitelist: OFF", on ? Ui.GOOD : Ui.WHITE, false,
            () -> session.toast(players.setWhitelistOn(!on, by)));
        boolean javaOnly = session.plugin.whitelist().isJavaOnly();
        ui.button(48, 119, 116, 17, "Java Only: " + (javaOnly ? "ON" : "OFF"), javaOnly ? Ui.GOOD : Ui.WHITE, false, () -> {
            session.plugin.whitelist().setJavaOnly(!javaOnly, by);
            session.redraw();
        });
        ui.text(4, 48, 141, 0.75f, Align.LEFT, "With the whitelist on, no", Ui.DIM);
        ui.text(4, 48, 150, 0.75f, Align.LEFT, "browser or Bedrock players.", Ui.DIM);
        ui.rectangle(3, 42, 163, 126, 1, Ui.LINE);
        ui.text(4, 48, 171, "Add by name", Ui.DIM);
        ui.button(48, 184, 116, 17, "Whitelist...", () -> Pages.askForPlayer(session, "Add to the whitelist",
            person -> act(session, Tab.WHITELIST, person, players.setWhitelisted(person, true, by))));
        ui.button(48, 205, 116, 17, "Give OP...", () -> Pages.askForPlayer(session, "Give op to",
            person -> act(session, Tab.OP, person, players.setOp(person, true, by))));
        ui.button(48, 226, 116, 17, "Ban...", () -> Pages.askForPlayer(session, "Ban a player",
            person -> askBan(session, person)));
        ui.button(48, 247, 116, 17, "Look Up...", () -> Pages.askForPlayer(session, "Look up a player", this::select));
    }

    private void act(MenuSession session, Tab show, Person person, Outcome outcome) {
        session.toast(outcome);
        if (!outcome.ok()) return;
        open(show);
        select(person);
    }

    // ---- middle: the list ----

    private void drawList(Ui ui, MenuSession session) {
        PlayerService players = session.plugin.players();
        String[] titles = {"Online", "Whitelist", "OP", "Banned"};
        for (Tab each : Tab.values()) {
            ui.button(180 + each.ordinal() * 67, 58, 65, 17, titles[each.ordinal()], Ui.WHITE, each == tab, () -> open(each));
        }
        boolean searching = !search.isEmpty();
        float searchWidth = searching ? 214 : 266;
        ui.rectangle(4, 180, 80, searchWidth, 16, ui.hovering(180, 80, searchWidth, 16) ? 0xFFFFFFFF : 0xFFA0A0A0);
        ui.rectangle(5, 181, 81, searchWidth - 2, 14, 0xFF000000);
        ui.text(6, 186, 84.5f, searching ? search : "Search...", searching ? Ui.WHITE : Ui.DIM);
        ui.clickable(180, 80, searchWidth, 16, () -> Prompt.playerName(session, "Search", text -> search = text));
        if (searching) ui.button(398, 80, 48, 16, "Clear", () -> search = "");

        List<Line> lines = lines(players, session.plugin.worlds());
        lines.removeIf(line -> !(line.person() != null ? line.person().name() : line.address()).toLowerCase().contains(search.toLowerCase()));
        if (lines.isEmpty()) {
            ui.text(4, 312, 190, 1, Align.CENTER, searching ? "Nobody matches your search" : "Nobody here", Ui.DIM);
        }
        list.draw(ui, 176, 101, 274, 23, 9, lines, (line, y) -> {
            boolean picked = line.person() != null ? line.person().equals(selected) : line.address().equals(selectedIp);
            boolean hover = ui.hovering(180, y, 264, 21);
            ui.rectangle(3, 180, y, 264, 21, picked ? 0xFF4A4A4A : hover ? 0xFF363636 : 0xFF1A1A1A);
            float textX = 186;
            if (line.person() != null) {
                ui.head(4, 184, y + 3, 15, line.person().id(), line.person().name());
                textX = 206;
            }
            ui.text(4, textX, y + 3, line.person() != null ? line.person().name() : line.address(), Ui.WHITE);
            ui.text(4, textX, y + 13, 0.75f, Align.LEFT, FontWidth.fit(line.detail(), 300), line.online() ? Ui.GOOD : Ui.DIM);
            ui.clickable(180, y, 264, 21, () -> {
                select(line.person());
                selectedIp = line.address();
            });
        });
    }

    private List<Line> lines(PlayerService players, WorldService worlds) {
        List<Line> lines = new ArrayList<>();
        switch (tab) {
            case ONLINE -> players.online().forEach(person -> {
                var player = Bukkit.getPlayer(person.id());
                if (player != null) lines.add(new Line(person, null, player.getPing() + " ms, " + worlds.of(player.getWorld()).title, true));
            });
            case WHITELIST -> players.whitelisted().forEach(person -> lines.add(status(person)));
            case OP -> players.ops().forEach(person -> lines.add(status(person)));
            case BANNED -> {
                players.bans().forEach(ban -> lines.add(new Line(ban.person(), null, time(ban) + ": " + ban.reason(), false)));
                for (IpBan ban : players.ipBans()) lines.add(new Line(null, ban.address(), "IP ban: " + ban.reason(), false));
            }
        }
        return lines;
    }

    private static Line status(Person person) {
        boolean online = Bukkit.getPlayer(person.id()) != null;
        return new Line(person, null, online ? "Online" : "Offline", online);
    }

    private static String time(Ban ban) {
        return ban.expires() == null ? "Forever" : Durations.format(Duration.between(Instant.now(), ban.expires().toInstant())) + " left";
    }

    private void open(Tab next) {
        tab = next;
        list = new ScrollList();
        select(null);
    }

    private void select(@Nullable Person person) {
        selected = person;
        selectedIp = null;
        confirmOp = null;
    }

    // ---- right: one player ----

    private void drawDetails(Ui ui, MenuSession session) {
        PlayerService players = session.plugin.players();
        String by = session.player.getName();
        float x = 460;
        ui.heading(4, x, 61, "Player details");
        ui.rectangle(3, 456, 76, 142, 1, Ui.LINE);
        if (selectedIp != null) {
            String address = selectedIp;
            ui.text(4, x, 84, address, Ui.WHITE);
            ui.text(4, x, 96, "Banned IP", Ui.BAD);
            ui.button(x, 112, 134, 17, "Unban", () -> {
                session.toast(players.unbanIp(address, by));
                selectedIp = null;
            });
            return;
        }
        if (selected == null) {
            ui.text(4, x, 84, "Select a player", Ui.DIM);
            return;
        }

        Person person = selected;
        OfflinePlayer player = Bukkit.getOfflinePlayer(person.id());
        boolean owner = session.plugin.rules().isOwner(person.id());
        Ban ban = players.banOf(person.id());
        ui.head(4, x, 83, 22, person.id(), person.name());
        ui.text(4, x + 28, 85, person.name(), Ui.WHITE);
        ui.text(4, x + 28, 96, player.isOnline() ? "Online" : "Offline", player.isOnline() ? Ui.GOOD : Ui.DIM);

        float y = 114;
        y = fact(ui, x, y, "OP", player.isOp() ? "Yes" : "No");
        y = fact(ui, x, y, "Whitelisted", player.isWhitelisted() ? "Yes" : "No");
        if (!player.isOnline() && player.getLastSeen() > 0) {
            y = fact(ui, x, y, "Last seen", Durations.format(Duration.between(Instant.ofEpochMilli(player.getLastSeen()), Instant.now())) + " ago");
        }
        y = fact(ui, x, y, "Banned", ban == null ? "No" : time(ban));
        if (ban != null) {
            y = fact(ui, x, y, "By", ban.source());
            ui.text(4, x, y, 0.75f, Align.LEFT, FontWidth.fit(ban.reason(), 178), Ui.DIM);
            y += 11;
        }
        y += 4;

        if (owner) {
            ui.text(4, x, y, "Owner", Ui.GOOD);
            ui.text(4, x, y + 11, 0.75f, Align.LEFT, "Can use everything. Can't be banned.", Ui.DIM);
            return;
        }
        y = action(ui, x, y, "Rules For This Player...", () -> session.open(new PersonPage(person)));
        if (player.isOnline()) {
            y = action(ui, x, y, "Kick...", () -> Prompt.reason(session, "Kick " + person.name(), "Kick",
                reason -> session.toast(players.kick(person, reason, by))));
        }
        y = action(ui, x, y, ban == null ? "Ban..." : "Edit Ban...", () -> askBan(session, person));
        if (ban != null) y = action(ui, x, y, "Unban", () -> session.toast(players.unban(person, by)));
        boolean sure = person.id().equals(confirmOp);
        y = action(ui, x, y, player.isOp() ? "Remove OP" : sure ? "Sure? Click Again" : "Give OP", () -> {
            if (player.isOp() || sure) {
                session.toast(players.setOp(person, !player.isOp(), by));
                confirmOp = null;
            } else {
                confirmOp = person.id();
            }
        });
        action(ui, x, y, player.isWhitelisted() ? "Remove From Whitelist" : "Add To Whitelist",
            () -> session.toast(players.setWhitelisted(person, !player.isWhitelisted(), by)));
    }

    private static float fact(Ui ui, float x, float y, String name, String value) {
        ui.text(4, x, y, name, Ui.DIM);
        ui.text(4, x + 134, y, 1, Align.RIGHT, FontWidth.fit(value, 130 - FontWidth.of(name)), Ui.WHITE);
        return y + 12;
    }

    private static float action(Ui ui, float x, float y, String label, Runnable click) {
        ui.button(x, y, 134, 17, label, click);
        return y + 20;
    }

    private void askBan(MenuSession session, Person person) {
        Ban old = session.plugin.players().banOf(person.id());
        Duration left = old == null || old.expires() == null ? null : Duration.between(Instant.now(), old.expires().toInstant());
        Prompt.ban(session, (old == null ? "Ban " : "Edit the ban of ") + person.name(), old == null ? "Ban" : "Save", left, old == null ? "" : old.reason(),
            (duration, reason) -> {
                Outcome outcome = session.plugin.players().ban(person, duration, reason, session.player.getName());
                act(session, Tab.BANNED, person, outcome);
            });
    }
}
