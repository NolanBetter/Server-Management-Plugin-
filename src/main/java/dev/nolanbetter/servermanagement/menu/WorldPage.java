package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import dev.nolanbetter.servermanagement.world.Role;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import dev.nolanbetter.servermanagement.world.WorldService;
import java.util.List;
import org.bukkit.entity.Player;

/** One world up close. */
final class WorldPage implements Page {
    private final WorldInfo info;

    WorldPage(WorldInfo info) {
        this.info = info;
    }

    @Override
    public void draw(Ui ui, MenuSession session) {
        WorldService worlds = session.plugin.worlds();
        ui.panel(36, 50, 568, 276);
        ui.button(46, 56, 50, 17, "< Back", session::back);
        ui.heading(4, 106, 61, info.title);
        ui.rectangle(3, 42, 78, 556, 1, Ui.LINE);

        ui.rectangle(4, 47, 85, 338, 191, 0xFF101010);
        WorldsPage.photo(ui, session, 48, 86, info, 64, 36, 5.25f);

        float x = 396, y = 88;
        List<Player> there = worlds.playersIn(info);
        if (info.isFriendWorld()) {
            ui.head(4, x, y, 16, info.creator.id(), info.creator.name());
            ui.text(4, x + 22, y, "Made by", Ui.DIM);
            ui.text(4, x + 22, y + 10, info.creator.name(), Ui.WHITE);
            y += 26;
        }
        y = fact(ui, x, y, "Here now", String.valueOf(there.size()));
        if (!info.kind.isEmpty()) y = fact(ui, x, y, "Type", info.kind);
        if (info.isFriendWorld()) {
            y = fact(ui, x, y, "Game mode", Pages.nice(info.gameMode));
            y = fact(ui, x, y, "Difficulty", Pages.nice(info.difficulty));
            y = fact(ui, x, y, "Nether and End", info.portals ? "Yes" : "No");
            Role role = worlds.role(session.player.getUniqueId(), info);
            fact(ui, x, y, "You can", role == Role.LOOK ? "Look around" : role.title);
        }
        if (!there.isEmpty()) {
            String names = String.join(", ", there.stream().map(Player::getName).toList());
            ui.text(4, 48, 284, FontWidth.fit("Here: " + names, 330), Ui.GOOD);
        }

        boolean open = worlds.mayJoin(session.player, info);
        boolean inside = there.contains(session.player);
        if (worlds.mayManage(session.player, info)) {
            ui.button(x, 212, 196, 18, "Settings...", () -> session.open(new WorldSettingsPage(info)));
            if (info.isFriendWorld()) ui.button(x, 234, 196, 18, "Players...", () -> session.open(new WorldPlayersPage(info)));
        }
        ui.button(x, 256, 196, 20, !open ? "Closed" : inside ? "Go To Spawn" : "Join", open ? Ui.GOOD : Ui.DIM, false, () -> WorldsPage.join(session, info));
        if (!open) ui.text(4, x + 98, 284, 0.75f, Align.CENTER, "Ask " + (info.isFriendWorld() ? info.creator.name() : session.plugin.rules().ownerLabel()) + " to let you in.", Ui.DIM);
    }

    private static float fact(Ui ui, float x, float y, String name, String value) {
        ui.text(4, x, y, name, Ui.DIM);
        ui.text(4, x + 196, y, 1, Align.RIGHT, FontWidth.fit(value, 190 - FontWidth.of(name)), Ui.WHITE);
        return y + 13;
    }
}
