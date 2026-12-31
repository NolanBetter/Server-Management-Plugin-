package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.PlayerService.Person;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import dev.nolanbetter.servermanagement.world.Role;
import dev.nolanbetter.servermanagement.world.WorldInfo;
import dev.nolanbetter.servermanagement.world.WorldInfo.Member;
import dev.nolanbetter.servermanagement.world.WorldService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Who is invited to a world and what each of them can do there. */
final class WorldPlayersPage implements Page {
    private final WorldInfo info;
    private final ScrollList list = new ScrollList();

    WorldPlayersPage(WorldInfo info) {
        this.info = info;
    }

    @Override
    public void draw(Ui ui, MenuSession session) {
        WorldService worlds = session.plugin.worlds();
        if (!worlds.mayManage(session.player, info) || !info.isFriendWorld()) {
            session.back();
            return;
        }
        ui.panel(36, 50, 568, 276);
        ui.button(46, 56, 50, 17, "< Back", session::back);
        ui.heading(4, 106, 61, FontWidth.fit(info.title + ": players", 260));
        ui.button(490, 56, 102, 17, "Invite...", () -> Pages.askForPlayer(session, "Invite to " + info.title, person -> {
            // Everybody can look around in an open world, so an invited friend gets to build.
            if (!person.id().equals(info.creator.id())) setRole(session, person, info.others == Role.EVERYTHING ? Role.EVERYTHING : Role.BUILD);
        }));
        ui.rectangle(3, 42, 78, 556, 1, Ui.LINE);
        ui.text(4, 48, 84, 0.75f, Align.LEFT, "Look: walk around.  Build: change blocks.  Everything: also TNT and mobs.  Op: manage this world.  Banned: can't join.", Ui.DIM);

        List<Person> people = people(worlds);
        if (people.isEmpty()) ui.text(4, 320, 190, 1, Align.CENTER, "Nobody is invited yet.", Ui.DIM);
        list.draw(ui, 42, 96, 556, 23, 9, people, (person, y) -> {
            ui.rectangle(3, 48, y, 536, 21, 0xFF1A1A1A);
            ui.head(4, 52, y + 3, 15, person.id(), person.name());
            Player online = Bukkit.getPlayer(person.id());
            boolean here = online != null && worlds.of(online.getWorld()) == info;
            ui.text(4, 74, y + 3, FontWidth.fit(person.name(), 105), Ui.WHITE);
            ui.text(4, 74, y + 13, 0.75f, Align.LEFT, here ? "Here now" : online != null ? "Online" : "Offline", here ? Ui.GOOD : Ui.DIM);
            if (here) ui.button(182, y + 2.5f, 40, 16, "Kick", () -> worlds.sendHome(online, "You were kicked from " + info.title + "."));
            Member member = info.members.get(person.id());
            // Only the creator picks ops, so they can't throw each other out.
            if (member != null && member.role() == Role.OP && !worlds.ownsWorld(session.player, info)) {
                ui.text(4, 580, y + 7, 1, Align.RIGHT, "Op, picked by the creator", Ui.DIM);
                return;
            }
            float x = 228;
            for (Role role : Role.values()) {
                // Banned last, away from the friendly ones.
                Role shown = Role.values()[(role.ordinal() + 1) % Role.values().length];
                if (shown == Role.OP && !worlds.ownsWorld(session.player, info)) continue;
                boolean current = member != null && member.role() == shown;
                float width = shown == Role.EVERYTHING ? 66 : shown == Role.OP ? 32 : 48;
                ui.button(x, y + 2.5f, width, 16, shown.title, !current ? Ui.DIM : shown == Role.BANNED ? Ui.BAD : Ui.GOOD, current,
                    () -> setRole(session, person, shown));
                x += width + 2;
            }
            if (member != null) ui.button(x + 8, y + 2.5f, 48, 16, "Remove", () -> {
                info.members.remove(person.id());
                worlds.changed(info);
                worlds.checkVisitors(info);
            });
        });
    }

    private void setRole(MenuSession session, Person person, Role role) {
        WorldService worlds = session.plugin.worlds();
        info.members.put(person.id(), new Member(person.name(), role));
        worlds.changed(info);
        worlds.checkVisitors(info);
    }

    /** Invited players, and whoever is there right now. */
    private List<Person> people(WorldService worlds) {
        Map<UUID, Person> people = new LinkedHashMap<>();
        info.members.forEach((id, member) -> people.put(id, new Person(id, member.name())));
        for (Player player : worlds.playersIn(info)) people.putIfAbsent(player.getUniqueId(), new Person(player.getUniqueId(), player.getName()));
        people.keySet().removeIf(id -> worlds.role(id, info) == Role.OP && !info.members.containsKey(id)); // the server owner
        people.remove(info.creator.id());
        return new ArrayList<>(people.values());
    }
}
