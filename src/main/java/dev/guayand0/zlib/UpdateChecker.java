package dev.guayand0.zlib;

import java.math.BigInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Utility class for comparing version strings. */
public class UpdateChecker {
    private static final Pattern VERSION = Pattern.compile(
            "v?(\\d+(?:\\.\\d+)*)(?:-([0-9A-Za-z.-]+))?(?:\\+[0-9A-Za-z.-]+)?",
            Pattern.CASE_INSENSITIVE);

    /**
     * Compares two version strings in the format x.x.x.
     *
     * @param currentVersion The current version.
     * @param lastVersion The version to compare against the current version.
     * @return A negative value if the last version is newer, zero if equal,
     *         or a positive value if the current version is newer.
     * @throws IllegalArgumentException If either version is missing or invalid.
     */
    public int compareVersions(String currentVersion, String lastVersion) {
        Matcher current = versionMatcher(currentVersion);
        Matcher latest = versionMatcher(lastVersion);
        String[] a = current.group(1).split("\\.");
        String[] b = latest.group(1).split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            BigInteger left = i < a.length ? new BigInteger(a[i]) : BigInteger.ZERO;
            BigInteger right = i < b.length ? new BigInteger(b[i]) : BigInteger.ZERO;
            int comparison = left.compareTo(right);
            if (comparison != 0) return comparison;
        }
        String preA = current.group(2);
        String preB = latest.group(2);
        if (preA == null || preB == null) {
            return preA == null ? (preB == null ? 0 : 1) : -1;
        }
        String[] pa = preA.split("\\.");
        String[] pb = preB.split("\\.");
        for (int i = 0; i < Math.min(pa.length, pb.length); i++) {
            boolean na = pa[i].matches("\\d+");
            boolean nb = pb[i].matches("\\d+");
            int comparison = na && nb ? new BigInteger(pa[i]).compareTo(new BigInteger(pb[i]))
                    : na != nb ? (na ? -1 : 1) : pa[i].compareTo(pb[i]);
            if (comparison != 0) return comparison;
        }
        return Integer.compare(pa.length, pb.length);
    }

    /**
     * Finds the highest valid version, ignoring missing or invalid values.
     *
     * @param versions The versions to compare.
     * @return The highest normalized version, or null if none are valid.
     */
    public String getHighestVersion(String... versions) {
        String best = null;
        if (versions == null) return null;
        for (String version : versions) {
            try {
                String candidate = normalizeVersion(version);
                if (best == null || compareVersions(best, candidate) < 0) best = candidate;
            } catch (IllegalArgumentException ignored) {
                // Ignore missing or invalid versions.
            }
        }
        return best;
    }

    /**
     * Normalizes a version by removing its optional prefix and build metadata.
     *
     * @param value The version to normalize.
     * @return The version number with any pre-release suffix.
     * @throws IllegalArgumentException If the version is missing or invalid.
     */
    private String normalizeVersion(String value) {
        Matcher matcher = versionMatcher(value);
        return matcher.group(1) + (matcher.group(2) == null ? "" : "-" + matcher.group(2));
    }

    /**
     * Validates a version and matches its components.
     *
     * @param value The version to validate.
     * @return The matcher containing the version components.
     * @throws IllegalArgumentException If the version is missing or invalid.
     */
    private Matcher versionMatcher(String value) {
        if (value == null) throw new IllegalArgumentException("Missing version");
        Matcher matcher = VERSION.matcher(value.trim());
        if (!matcher.matches()) throw new IllegalArgumentException("Invalid version: " + value);
        return matcher;
    }

}
