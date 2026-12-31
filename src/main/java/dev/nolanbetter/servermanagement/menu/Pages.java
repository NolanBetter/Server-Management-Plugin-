package dev.nolanbetter.servermanagement.menu;

import dev.nolanbetter.servermanagement.Feature;
import dev.nolanbetter.servermanagement.PlayerService.Outcome;
import dev.nolanbetter.servermanagement.PlayerService.Person;
import dev.nolanbetter.servermanagement.Rules;
import dev.nolanbetter.servermanagement.Rules.Access;
import dev.nolanbetter.servermanagement.world.Role;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.GameMode;

/** Pieces that more than one page uses. */
final class Pages {
    private Pages() {}

    /** SURVIVAL becomes "Survival". */
    static String nice(Enum<?> value) {
        return value.name().charAt(0) + value.name().substring(1).toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    /** The option after this one, starting over at the end. */
    static <E extends Enum<E>> E next(E current) {
        E[] all = current.getDeclaringClass().getEnumConstants();
        return all[(current.ordinal() + 1) % all.length];
    }

    static GameMode nextGameMode(GameMode current) {
        return switch (current) {
            case SURVIVAL -> GameMode.CREATIVE;
            case CREATIVE -> GameMode.ADVENTURE;
            default -> GameMode.SURVIVAL;
        };
    }

    /** Banning everyone makes no sense, so that one is skipped. */
    static Role nextRole(Role current) {
        return switch (current) {
            case LOOK -> Role.BUILD;
            case BUILD -> Role.EVERYTHING;
            default -> Role.LOOK;
        };
    }

    /** What a role lets somebody do, in a few words. */
    static String describe(Role role) {
        return switch (role) {
            case BANNED -> "Nothing";
            case LOOK -> "Look around";
            case BUILD -> "Build";
            case EVERYTHING -> "Everything";
            case OP -> "Manage it";
        };
    }

    /** Cuts text into lines that fit, at spaces. */
    static List<String> wrap(String text, float width) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\\R", -1)) {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.split(" ")) {
                String longer = line.isEmpty() ? word : line + " " + word;
                if (FontWidth.of(longer) <= width || line.isEmpty()) {
                    line = new StringBuilder(longer);
                } else {
                    lines.add(line.toString());
                    line = new StringBuilder(word);
                }
            }
            lines.add(line.toString());
        }
        return lines;
    }

    static void logged(MenuSession session, String what) {
        session.plugin.activity().add(session.player.getName(), what, false);
    }

    /** Switches a feature between only the owner and everyone. */
    static void ruleButton(Ui ui, MenuSession session, float x, float y, float width, Feature feature) {
        Rules rules = session.plugin.rules();
        boolean everyone = rules.everyone(feature);
        ui.button(x, y, width, 17, everyone ? "Everyone" : "Only You", everyone ? Ui.WARN : Ui.GOOD, false, () -> {
            rules.setEveryone(feature, !everyone);
            logged(session, "set " + feature.title + " to " + (everyone ? "owner only" : "everyone"));
        });
    }

    /** Normal / Allow / Block for one player and one feature. */
    static void accessButtons(Ui ui, MenuSession session, float x, float y, Person person, Feature feature) {
        Access current = session.plugin.rules().access(person.id(), feature);
        accessButton(ui, session, x, y, person, feature, "Normal", Access.DEFAULT, current);
        accessButton(ui, session, x + 58, y, person, feature, "Allow", Access.ALLOWED, current);
        accessButton(ui, session, x + 116, y, person, feature, "Block", Access.BLOCKED, current);
    }

    private static void accessButton(Ui ui, MenuSession session, float x, float y, Person person, Feature feature,
                                     String label, Access access, Access current) {
        var color = access != current ? Ui.DIM : switch (access) {
            case DEFAULT -> Ui.WHITE;
            case ALLOWED -> Ui.GOOD;
            case BLOCKED -> Ui.BAD;
        };
        ui.button(x, y, 56, 16, label, color, access == current, () -> {
            if (access == current) return;
            session.plugin.rules().setAccess(person.id(), person.name(), List.of(feature), access);
            logged(session, switch (access) {
                case DEFAULT -> person.name() + " follows the normal rule for " + feature.title + " again";
                case ALLOWED -> "allowed " + person.name() + " to use " + feature.title;
                case BLOCKED -> "blocked " + person.name() + " from " + feature.title;
            });
        });
    }

    /** Asks for a name, finds that player and does something with them. */
    static void askForPlayer(MenuSession session, String title, java.util.function.Consumer<Person> then) {
        Prompt.playerName(session, title, name -> session.plugin.players().find(name, person -> {
            if (session.isClosed()) return;
            if (person == null) session.toast(new Outcome(false, "There is no account called " + name + "."));
            else then.accept(person);
            session.redraw();
        }));
    }
}
