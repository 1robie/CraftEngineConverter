package fr.robie.craftengineconverter.api.utils;

import fr.robie.messageflow.logger.Logger;
import io.papermc.paper.ServerBuildInfo;
import org.bukkit.Bukkit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A Minecraft version, compared numerically part by part.
 *
 * <p>Handles both numbering schemes: {@code 1.21.4} and the year-based {@code 26.4.1} that Mojang
 * uses since 2026. Since 26 is greater than 1, every 26.x version sorts after every 1.x one.
 */
public final class MinecraftVersion implements Comparable<MinecraftVersion> {
    private static final Map<String, MinecraftVersion> PARSE_CACHE = new ConcurrentHashMap<>();

    /** The oldest version the plugin supports (the {@code api-version} in paper-plugin.yml). */
    public static final MinecraftVersion V1_21_4 = new MinecraftVersion(1, 21, 4);
    /** {@code minecraft:chain} was renamed to {@code minecraft:iron_chain}. */
    public static final MinecraftVersion V1_21_9 = new MinecraftVersion(1, 21, 9);
    public static final MinecraftVersion V1_21_11 = new MinecraftVersion(1, 21, 11);
    /** First year-based version, and the first that needs Java 25. */
    public static final MinecraftVersion V26_1 = new MinecraftVersion(26, 1, 0);

    private static volatile MinecraftVersion currentVersion;

    private final int major;
    private final int minor;
    private final int patch;

    private MinecraftVersion(int major, int minor, int patch) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;
    }

    public static MinecraftVersion getCurrentVersion() {
        MinecraftVersion version = currentVersion;
        if (version == null) {
            version = parse(readServerVersion());
            currentVersion = version;
        }
        return version;
    }

    /**
     * The server's Minecraft version string, or {@code null} without a server (unit tests), which
     * {@link #parse} turns into 0.0.0.
     *
     * <p>{@link ServerBuildInfo#minecraftVersionId()} is the plain version ("1.21.4", "26.4.1"). The
     * Bukkit version is the fallback: its format changed with 26.x ("1.21.4-R0.1-SNAPSHOT" before,
     * "26.1.2.build.74-stable" after), and {@link #parse} reads both.
     */
    @Nullable
    private static String readServerVersion() {
        try {
            return ServerBuildInfo.buildInfo().minecraftVersionId();
        } catch (LinkageError | RuntimeException ignored) {
            // No Paper server behind the API (unit tests, or a fork without ServerBuildInfo).
        }
        try {
            return Bukkit.getBukkitVersion();
        } catch (LinkageError | RuntimeException ignored) {
            return null;
        }
    }

    @NotNull
    public static MinecraftVersion parse(@Nullable String rawVersion) {
        if (rawVersion == null || rawVersion.isBlank()) {
            return new MinecraftVersion(0, 0, 0);
        }
        return PARSE_CACHE.computeIfAbsent(rawVersion, raw -> {
            String clean = raw.strip();
            int dash = clean.indexOf('-');
            if (dash >= 0) clean = clean.substring(0, dash);
            // Only the leading numeric parts count: "26.1.2.build.74" is 26.1.2.
            String[] parts = clean.split("\\.");
            try {
                int major = Integer.parseInt(parts[0]);
                int minor = parts.length > 1 && isNumber(parts[1]) ? Integer.parseInt(parts[1]) : 0;
                int patch = parts.length > 2 && isNumber(parts[1]) && isNumber(parts[2]) ? Integer.parseInt(parts[2]) : 0;
                return new MinecraftVersion(major, minor, patch);
            } catch (NumberFormatException e) {
                Logger.error("Could not parse Minecraft value '" + raw + "'. Version-gated classes will be skipped. (" + e.getMessage() + ")", e);
                return new MinecraftVersion(0, 0, 0);
            }
        });
    }

    private static boolean isNumber(String part) {
        if (part.isEmpty()) return false;
        for (int i = 0; i < part.length(); i++) {
            if (!Character.isDigit(part.charAt(i))) return false;
        }
        return true;
    }

    /**
     * Returns {@code true} if this value is greater than or equal to {@code other}.
     */
    public boolean isAtLeast(MinecraftVersion other) {
        return this.compareTo(other) >= 0;
    }

    /**
     * Returns {@code true} if this value is less than or equal to {@code other}.
     */
    public boolean isAtMost(MinecraftVersion other) {
        return this.compareTo(other) <= 0;
    }

    public boolean isBefore(MinecraftVersion other) {
        return this.compareTo(other) < 0;
    }

    public boolean isAfter(MinecraftVersion other) {
        return this.compareTo(other) > 0;
    }

    public int getMajor() {
        return this.major;
    }

    public int getMinor() {
        return this.minor;
    }

    public int getPatch() {
        return this.patch;
    }

    @Override
    public int compareTo(MinecraftVersion other) {
        if (this.major != other.major) {
            return Integer.compare(this.major, other.major);
        }
        if (this.minor != other.minor) {
            return Integer.compare(this.minor, other.minor);
        }
        return Integer.compare(this.patch, other.patch);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof MinecraftVersion other)) return false;
        return this.major == other.major && this.minor == other.minor && this.patch == other.patch;
    }

    @Override
    public int hashCode() {
        return 31 * (31 * this.major + this.minor) + this.patch;
    }

    @Override
    public String toString() {
        return this.major + "." + this.minor + (this.patch != 0 ? "." + this.patch : "");
    }
}
