package dev.nolanbetter.servermanagement;

import com.destroystokyo.paper.profile.PlayerProfile;
import dev.nolanbetter.servermanagement.bedrock.Bedrock;
import dev.nolanbetter.servermanagement.menu.ClientView;
import io.papermc.paper.ban.BanListType;
import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import org.bukkit.BanEntry;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.ban.IpBanList;
import org.bukkit.ban.ProfileBanList;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerKickEvent;
import org.jspecify.annotations.Nullable;

/** Looking up players and changing their ban, op and whitelist status. Used by both the menu and the console. */
public final class PlayerService {
    public record Person(UUID id, String name) {}

    public record Outcome(boolean ok, String message) {
        static Outcome good(String message) {
            return new Outcome(true, message);
        }

        static Outcome bad(String message) {
            return new Outcome(false, message);
        }
    }

    public record Ban(Person person, String reason, String source, Date created, @Nullable Date expires) {}

    public record IpBan(String address, String reason) {}

    private static final Pattern JAVA_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private final ServerManagement plugin;

    PlayerService(ServerManagement plugin) {
        this.plugin = plugin;
    }

    /** Also works for players who were added by name and never joined. */
    public String nameOf(OfflinePlayer player) {
        String name = player.getName();
        if (name == null || name.isEmpty()) name = plugin.rules().rememberedName(player.getUniqueId());
        return name != null ? name : player.getUniqueId().toString().substring(0, 8);
    }

    private Person person(OfflinePlayer player) {
        return new Person(player.getUniqueId(), nameOf(player));
    }

    // ---- lists ----

    /** Real players only. Fight Bots and other fake players are left out. */
    public List<Person> online() {
        return sorted(Bukkit.getOnlinePlayers().stream().filter(ClientView::isRealPlayer).map(this::person).toList());
    }

    public List<Person> whitelisted() {
        return sorted(Bukkit.getWhitelistedPlayers().stream().map(this::person).toList());
    }

    public List<Person> ops() {
        return sorted(Bukkit.getOperators().stream().map(this::person).toList());
    }

    public List<Ban> bans() {
        ProfileBanList list = Bukkit.getBanList(BanListType.PROFILE);
        Set<BanEntry<PlayerProfile>> entries = list.getEntries();
        List<Ban> bans = new ArrayList<>();
        for (BanEntry<PlayerProfile> entry : entries) {
            Ban ban = ban(entry);
            if (ban != null) bans.add(ban);
        }
        bans.sort(Comparator.comparing(ban -> ban.person().name(), String.CASE_INSENSITIVE_ORDER));
        return bans;
    }

    public @Nullable Ban banOf(UUID id) {
        for (Ban ban : bans()) {
            if (ban.person().id().equals(id)) return ban;
        }
        return null;
    }

    private @Nullable Ban ban(BanEntry<PlayerProfile> entry) {
        PlayerProfile profile = entry.getBanTarget();
        if (profile.getId() == null) return null;
        if (entry.getExpiration() != null && entry.getExpiration().before(new Date())) return null;
        String name = profile.getName() != null ? profile.getName() : nameOf(Bukkit.getOfflinePlayer(profile.getId()));
        return new Ban(new Person(profile.getId(), name), entry.getReason() == null ? "No reason given" : entry.getReason(),
            entry.getSource(), entry.getCreated(), entry.getExpiration());
    }

    public List<IpBan> ipBans() {
        IpBanList list = Bukkit.getBanList(BanListType.IP);
        Set<BanEntry<InetAddress>> entries = list.getEntries();
        return entries.stream()
            .map(entry -> new IpBan(entry.getBanTarget().getHostAddress(), entry.getReason() == null ? "No reason given" : entry.getReason()))
            .sorted(Comparator.comparing(IpBan::address)).toList();
    }

    private static List<Person> sorted(Collection<Person> people) {
        return people.stream().sorted(Comparator.comparing(Person::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    // ---- finding a player by name ----

    /** Finds a player by name and hands them over on the main thread, or null if there is no such account. */
    public void find(String name, Consumer<@Nullable Person> then) {
        Person known = findKnown(name);
        if (known != null) {
            then.accept(known);
            return;
        }
        Bedrock bedrock = plugin.bedrock();
        if (bedrock != null && bedrock.isBedrockName(name)) {
            bedrock.lookUp(name).thenAccept(person -> Bukkit.getScheduler().runTask(plugin, () -> then.accept(person)));
            return;
        }
        if (!JAVA_NAME.matcher(name).matches()) {
            then.accept(plugin.web() == null ? null : plugin.web().find(name));
            return;
        }
        // The first lookup of a name asks Mojang, which can take a moment, so it doesn't run on the main thread.
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            OfflinePlayer player = Bukkit.getOfflinePlayer(name);
            // Without a real account Paper makes up an id from the name. On a cracked server that is how it should be.
            boolean exists = player.getUniqueId().version() == 4 || !Bukkit.getServerConfig().isProxyOnlineMode();
            Bukkit.getScheduler().runTask(plugin, () -> then.accept(exists ? person(player) : null));
        });
    }

    /** Looks the player up by name when the server hasn't met them, so the op and whitelist files get their name too. */
    private OfflinePlayer offline(Person person) {
        OfflinePlayer player = Bukkit.getOfflinePlayer(person.id());
        if (player.getName() != null) return player;
        // The files keep an empty name for players who never joined, so remember it here.
        plugin.rules().rememberName(person.id(), person.name());
        if (!JAVA_NAME.matcher(person.name()).matches()) return player;
        OfflinePlayer named = Bukkit.getOfflinePlayer(person.name());
        return named.getUniqueId().equals(person.id()) ? named : player;
    }

    private @Nullable Person findKnown(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return person(online);
        List<Person> known = new ArrayList<>(ops());
        known.addAll(whitelisted());
        bans().forEach(ban -> known.add(ban.person()));
        plugin.rules().exceptions().forEach((id, entry) -> known.add(new Person(id, entry.name())));
        for (Person person : known) {
            if (person.name().equalsIgnoreCase(name)) return person;
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        return cached == null ? null : person(cached);
    }

    // ---- actions ----

    public Outcome kick(Person person, String reason, String by) {
        Player online = Bukkit.getPlayer(person.id());
        if (online == null) return Outcome.bad(person.name() + " is not online.");
        if (plugin.rules().isOwner(person.id())) return Outcome.bad("You can't kick an owner.");
        online.kick(Component.text(reason.isBlank() ? "You were kicked from the server." : reason), PlayerKickEvent.Cause.KICKED);
        return done(by, "kicked " + person.name() + (reason.isBlank() ? "" : " (" + reason + ")"), "Kicked " + person.name() + ".");
    }

    /** Bans someone, or changes the ban they already have. A null duration means forever. */
    public Outcome ban(Person person, @Nullable Duration duration, String reason, String by) {
        if (plugin.rules().isOwner(person.id())) return Outcome.bad("You can't ban an owner.");
        boolean edit = banOf(person.id()) != null;
        String shown = reason.isBlank() ? "Banned from this server." : reason;
        ProfileBanList list = Bukkit.getBanList(BanListType.PROFILE);
        Instant expires = duration == null ? null : Instant.now().plus(duration);
        list.addBan(Bukkit.createProfile(person.id(), person.name()), shown, expires, by);
        String time = duration == null ? "forever" : "for " + Durations.format(duration);
        Player online = Bukkit.getPlayer(person.id());
        if (online != null) {
            online.kick(Component.text("You are banned " + time + ".\n" + shown), PlayerKickEvent.Cause.BANNED);
        }
        return done(by, (edit ? "changed the ban of " : "banned ") + person.name() + " " + time + " (" + shown + ")",
            (edit ? "Changed the ban: " : "Banned ") + person.name() + " " + time + ".");
    }

    public Outcome unban(Person person, String by) {
        if (banOf(person.id()) == null) return Outcome.bad(person.name() + " is not banned.");
        ProfileBanList list = Bukkit.getBanList(BanListType.PROFILE);
        list.pardon(Bukkit.createProfile(person.id(), person.name()));
        return done(by, "unbanned " + person.name(), "Unbanned " + person.name() + ".");
    }

    public Outcome unbanIp(String address, String by) {
        IpBanList list = Bukkit.getBanList(BanListType.IP);
        Set<BanEntry<InetAddress>> entries = list.getEntries();
        for (BanEntry<InetAddress> entry : entries) {
            if (!entry.getBanTarget().getHostAddress().equals(address)) continue;
            list.pardon(entry.getBanTarget());
            return done(by, "unbanned the IP " + address, "Unbanned " + address + ".");
        }
        return Outcome.bad(address + " is not banned.");
    }

    public Outcome setOp(Person person, boolean op, String by) {
        OfflinePlayer player = offline(person);
        if (player.isOp() == op) return Outcome.bad(person.name() + (op ? " already has op." : " doesn't have op."));
        plugin.opGuard().trustThisTick();
        player.setOp(op);
        if (player.getPlayer() != null) player.getPlayer().updateCommands();
        return op ? done(by, "gave op to " + person.name(), person.name() + " now has op.")
            : done(by, "took op from " + person.name(), person.name() + " no longer has op.");
    }

    public Outcome setWhitelisted(Person person, boolean on, String by) {
        OfflinePlayer player = offline(person);
        if (player.isWhitelisted() == on) return Outcome.bad(person.name() + (on ? " is already whitelisted." : " isn't whitelisted."));
        player.setWhitelisted(on);
        return on ? done(by, "whitelisted " + person.name(), "Added " + person.name() + " to the whitelist.")
            : done(by, "removed " + person.name() + " from the whitelist", "Removed " + person.name() + " from the whitelist.");
    }

    public Outcome setWhitelistOn(boolean on, String by) {
        Bukkit.setWhitelist(on);
        return done(by, "turned the whitelist " + (on ? "on" : "off"), "The whitelist is " + (on ? "on" : "off") + "."
            + (on && plugin.whitelist().isJavaOnly() ? " Only Java players on it can join." : ""));
    }

    private Outcome done(String by, String logged, String message) {
        plugin.activity().add(by, logged, false);
        return Outcome.good(message);
    }
}
