package dev.nolanbetter.servermanagement.menu;

import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.bukkit.entity.Player;

/**
 * Which tabs a menu has. The first tab is the home page.
 *
 * @param mayUse   checked the whole time the menu is open
 * @param subtitle the small line under the player's name
 */
record Menu(Predicate<Player> mayUse, Function<Player, String> subtitle, List<Tab> tabs) {
    record Tab(String title, Supplier<Page> page) {}
}
