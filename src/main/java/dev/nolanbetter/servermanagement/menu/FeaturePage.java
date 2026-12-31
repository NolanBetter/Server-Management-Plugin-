package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.Feature;
import dev.nolanbetter.servermanagement.PlayerService;
import dev.nolanbetter.servermanagement.PlayerService.Person;
import dev.nolanbetter.servermanagement.Rules;
import dev.nolanbetter.servermanagement.menu.Canvas.Align;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;

/** Which players are an exception to one rule. */
final class FeaturePage implements Page {
    private final Feature feature;
    private final ScrollList list = new ScrollList();
    /** Players added by name on this page, so they show up before they have a setting. */
    private final Map<UUID, Person> added = new LinkedHashMap<>();

    FeaturePage(Feature feature) {
        this.feature = feature;
    }

    @Override
    public void draw(Ui ui, MenuSession session) {
        ui.panel(36, 50, 568, 276);
        ui.button(46, 56, 50, 17, "< Back", () -> session.open(new RulesPage()));
        ui.icon(4, 104, 57, 14, feature.iconAtlas, feature.iconSprite);
        ui.heading(4, 124, 61, feature.title);
        ui.button(376, 56, 108, 17, "Add Player...", () -> Pages.askForPlayer(session, feature.title + ": add a player",
            person -> added.put(person.id(), person)));
        Pages.ruleButton(ui, session, 490, 56, 102, feature);
        ui.rectangle(3, 42, 78, 556, 1, Ui.LINE);
        ui.text(4, 48, 84, 0.75f, Align.LEFT, "Normal follows the rule. Allow and Block only count for that one player.", Ui.DIM);

        List<Person> people = people(session);
        if (people.isEmpty()) ui.text(4, 320, 190, 1, Align.CENTER, "No other players yet. Add one by name.", Ui.DIM);
        list.draw(ui, 42, 96, 556, 23, 9, people, (person, y) -> {
            ui.rectangle(3, 48, y, 536, 21, 0xFF1A1A1A);
            ui.head(4, 52, y + 3, 15, person.id(), person.name());
            boolean online = Bukkit.getPlayer(person.id()) != null;
            ui.text(4, 74, y + 3, person.name(), Ui.WHITE);
            ui.text(4, 74, y + 13, 0.75f, Align.LEFT, online ? "Online" : "Offline", online ? Ui.GOOD : Ui.DIM);
            Pages.accessButtons(ui, session, 406, y + 2.5f, person, feature);
        });
    }

    /** Everyone worth showing: players with a setting first, then online, then the rest. */
    private List<Person> people(MenuSession session) {
        Rules rules = session.plugin.rules();
        PlayerService players = session.plugin.players();
        Map<UUID, Person> people = new LinkedHashMap<>(added);
        rules.exceptions().forEach((id, entry) -> people.put(id, new Person(id, entry.name())));
        for (List<Person> group : List.of(players.online(), players.ops(), players.whitelisted())) {
            for (Person person : group) people.putIfAbsent(person.id(), person);
        }
        people.keySet().removeIf(rules::isOwner);
        List<Person> sorted = new ArrayList<>(people.values());
        sorted.sort(Comparator.<Person>comparingInt(person -> added.containsKey(person.id()) ? 0
                : rules.access(person.id(), feature) != Rules.Access.DEFAULT ? 1
                : Bukkit.getPlayer(person.id()) != null ? 2 : 3)
            .thenComparing(Person::name, String.CASE_INSENSITIVE_ORDER));
        return sorted;
    }
}
