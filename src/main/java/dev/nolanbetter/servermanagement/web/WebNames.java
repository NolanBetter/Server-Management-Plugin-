package dev.nolanbetter.servermanagement.web;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/** The names and ids of browser players, made so that they can never be the ones of somebody with an account. */
final class WebNames {
    private static final Pattern FINE = Pattern.compile("[A-Za-z0-9_]{3,16}");
    private static final int LONGEST = 16;

    private WebNames() {}

    /** If somebody can use this name, without the part that we put in front. */
    static boolean isFine(String name) {
        return FINE.matcher(name).matches();
    }

    /** Java names can't have a dash, so nobody else can have a name that starts like this. */
    static String full(String prefix, String name) {
        String full = prefix + name;
        return full.length() > LONGEST ? full.substring(0, LONGEST) : full;
    }

    /** The same for "Nolan" and "nolan", so one can't pose as the other. */
    static UUID id(String fullName) {
        return UUID.nameUUIDFromBytes(("BrowserPlayer:" + fullName.toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8));
    }
}
