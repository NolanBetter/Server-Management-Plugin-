package dev.nolanbetter.servermanagement.web;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jspecify.annotations.Nullable;

/**
 * The passwords of browser players, kept as a slow hash that can't be turned back into the password. Used from several
 * threads, so the slow part happens outside the lock.
 */
public final class WebAccounts {
    /** Eaglercraft refuses to remember anything for longer. */
    static final Duration REMEMBERED = Duration.ofDays(7);
    private static final int ROUNDS = 150_000, SALT = 16, HASH_BITS = 256, TOKEN = 32, MOST_BROWSERS = 5;
    /** Without letters that look alike, because the owner reads it out to somebody. */
    private static final String READABLE = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final int READABLE_LENGTH = 8;

    private record Secret(byte[] salt, byte[] hash) {}

    private static final class Account {
        final String name;
        Secret secret;
        /** Hashes of the tokens that remembered browsers have, with the time they run out. */
        final Map<String, Long> browsers = new HashMap<>();

        Account(String name, Secret secret) {
            this.name = name;
            this.secret = secret;
        }
    }

    private final SecureRandom random = new SecureRandom();
    private final Path file;
    private final Map<UUID, Account> accounts = new HashMap<>();

    WebAccounts(File file) {
        this.file = file.toPath();
        YamlConfiguration saved = YamlConfiguration.loadConfiguration(file);
        for (String id : saved.getKeys(false)) {
            ConfigurationSection entry = saved.getConfigurationSection(id);
            if (entry == null) continue;
            Account account = new Account(entry.getString("name", ""), new Secret(bytes(entry.getString("salt", "")), bytes(entry.getString("password", ""))));
            ConfigurationSection browsers = entry.getConfigurationSection("browsers");
            if (browsers != null) browsers.getKeys(false).forEach(token -> account.browsers.put(token, browsers.getLong(token)));
            accounts.put(UUID.fromString(id), account);
        }
    }

    public synchronized boolean exists(String name) {
        return accounts.containsKey(WebNames.id(name));
    }

    /** How the name was written when it was made, or null if nobody has it. */
    public synchronized @Nullable String find(String name) {
        Account account = accounts.get(WebNames.id(name));
        return account == null ? null : account.name;
    }

    public synchronized List<String> names() {
        return accounts.values().stream().map(account -> account.name).sorted(Comparator.comparing(String::toLowerCase)).toList();
    }

    /** False if somebody else took the name in the meantime. */
    boolean create(String name, byte[] password) throws IOException {
        Secret secret = hide(password);
        synchronized (this) {
            if (accounts.putIfAbsent(WebNames.id(name), new Account(name, secret)) != null) return false;
            save();
            return true;
        }
    }

    boolean check(String name, byte[] password) {
        Secret secret;
        synchronized (this) {
            Account account = accounts.get(WebNames.id(name));
            if (account == null) return false;
            secret = account.secret;
        }
        return MessageDigest.isEqual(secret.hash, hash(password, secret.salt));
    }

    /** Gives an account a new password and forgets every browser. Returns the password, or null if there is no such account. */
    public @Nullable String newPassword(String name) throws IOException {
        StringBuilder password = new StringBuilder();
        for (int i = 0; i < READABLE_LENGTH; i++) password.append(READABLE.charAt(random.nextInt(READABLE.length())));
        Secret secret = hide(password.toString().getBytes(StandardCharsets.UTF_8));
        synchronized (this) {
            Account account = accounts.get(WebNames.id(name));
            if (account == null) return null;
            account.secret = secret;
            account.browsers.clear();
            save();
        }
        return password.toString();
    }

    /** Makes a token that this browser can show next time instead of the password. */
    synchronized byte[] remember(String name) throws IOException {
        byte[] token = new byte[TOKEN];
        random.nextBytes(token);
        Account account = accounts.get(WebNames.id(name));
        if (account == null) return token;
        forgetOld(account);
        while (account.browsers.size() >= MOST_BROWSERS) {
            account.browsers.remove(new ArrayList<>(account.browsers.entrySet()).stream().min(Map.Entry.comparingByValue()).orElseThrow().getKey());
        }
        account.browsers.put(fingerprint(token), System.currentTimeMillis() + REMEMBERED.toMillis());
        save();
        return token;
    }

    synchronized boolean remembers(String name, byte @Nullable [] token) {
        Account account = accounts.get(WebNames.id(name));
        if (account == null || token == null || token.length != TOKEN) return false;
        forgetOld(account);
        return account.browsers.containsKey(fingerprint(token));
    }

    private static void forgetOld(Account account) {
        account.browsers.values().removeIf(until -> until < System.currentTimeMillis());
    }

    /** Writes a second file first, so a crash in the middle can't lose everybody's password. */
    private void save() throws IOException {
        YamlConfiguration saved = new YamlConfiguration();
        accounts.forEach((id, account) -> {
            ConfigurationSection entry = saved.createSection(id.toString());
            entry.set("name", account.name);
            entry.set("salt", text(account.secret.salt));
            entry.set("password", text(account.secret.hash));
            account.browsers.forEach((token, until) -> entry.set("browsers." + token, until));
        });
        Path fresh = file.resolveSibling(file.getFileName() + ".new");
        Files.createDirectories(file.toAbsolutePath().getParent());
        Files.writeString(fresh, saved.saveToString());
        try {
            Files.move(fresh, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    // ---- hashing ----

    private Secret hide(byte[] password) {
        byte[] salt = new byte[SALT];
        random.nextBytes(salt);
        return new Secret(salt, hash(password, salt));
    }

    private static byte[] hash(byte[] password, byte[] salt) {
        // One letter for each byte, so this works the same for every kind of text.
        char[] letters = new String(password, StandardCharsets.ISO_8859_1).toCharArray();
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(letters, salt, ROUNDS, HASH_BITS)).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("This Java can't check passwords", e);
        }
    }

    private static String fingerprint(byte[] token) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(token));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("This Java can't check passwords", e);
        }
    }

    private static String text(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static byte[] bytes(String text) {
        return Base64.getDecoder().decode(text);
    }
}
