package fr.robie.craftengineconverter.api.utils;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class PluginVersion implements Comparable<PluginVersion> {
    private static final Map<String, PluginVersion> PARSE_CACHE = new ConcurrentHashMap<>();

    private final int[] segments;

    private PluginVersion(int[] segments) {
        this.segments = segments;
    }

    /** The segments without trailing zeros, so 1.0 and 1.0.0 hash alike as they compare alike. */
    private static int[] stripTrailingZeros(int[] segments) {
        int end = segments.length;
        while (end > 0 && segments[end - 1] == 0) {
            end--;
        }
        return end == segments.length ? segments : Arrays.copyOf(segments, end);
    }

    @NotNull
    public static PluginVersion parse(@Nullable String rawVersion) {
        if (rawVersion == null || rawVersion.isBlank()) {
            return new PluginVersion(new int[]{0});
        }
        return PARSE_CACHE.computeIfAbsent(rawVersion, raw -> {
            String clean = raw.contains("-") ? raw.substring(0, raw.indexOf('-')) : raw;
            String[] parts = clean.split("\\.");
            int[] segments = new int[parts.length];
            for (int i = 0; i < parts.length; i++) {
                String part = parts[i].replaceAll("[^0-9]", "");
                try {
                    segments[i] = part.isEmpty() ? 0 : Integer.parseInt(part);
                } catch (NumberFormatException e) {
                    segments[i] = 0;
                }
            }
            return new PluginVersion(segments);
        });
    }

    @Override
    public int compareTo(@NotNull PluginVersion other) {
        // Segment by segment from the major one, a missing segment counting as zero: 1.0 is 1.0.0.
        int length = Math.max(this.segments.length, other.segments.length);
        for (int i = 0; i < length; i++) {
            int mine = i < this.segments.length ? this.segments[i] : 0;
            int theirs = i < other.segments.length ? other.segments[i] : 0;
            if (mine != theirs) {
                return Integer.compare(mine, theirs);
            }
        }
        return 0;
    }

    public boolean isNewerThan(@NotNull PluginVersion other) { return this.compareTo(other) > 0; }
    public boolean isOlderThan(@NotNull PluginVersion other) { return this.compareTo(other) < 0; }
    public boolean isSameAs(@NotNull PluginVersion other) { return this.compareTo(other) == 0; }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof PluginVersion other)) return false;
        return this.compareTo(other) == 0;
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(stripTrailingZeros(this.segments));
    }

    @Override
    public String toString() {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < this.segments.length; i++) {
            if (i > 0) builder.append('.');
            builder.append(this.segments[i]);
        }
        return builder.toString();
    }
}
