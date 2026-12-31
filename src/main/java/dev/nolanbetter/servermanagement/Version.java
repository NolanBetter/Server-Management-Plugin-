package dev.nolanbetter.servermanagement;

import java.util.Arrays;

/** Compares version numbers such as 1.2.10 and 1.2.9, or 26.2 and 26.4.1. */
public final class Version {
    private Version() {}

    public static boolean isNewer(String candidate, String current) {
        int[] a = numbers(candidate), b = numbers(current);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int left = i < a.length ? a[i] : 0, right = i < b.length ? b[i] : 0;
            if (left != right) return left > right;
        }
        return false;
    }

    private static int[] numbers(String version) {
        return Arrays.stream(version.replaceFirst("^v", "").split("[-+ ]", 2)[0].split("\\."))
            .mapToInt(part -> part.matches("\\d{1,9}") ? Integer.parseInt(part) : 0).toArray();
    }
}
