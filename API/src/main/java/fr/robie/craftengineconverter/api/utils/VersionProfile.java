package fr.robie.craftengineconverter.api.utils;

import fr.robie.messageflow.logger.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the Minecraft version the converter writes for supports, so converters ask instead of
 * checking version numbers themselves.
 *
 * <p>CraftEngine reads the converted configuration on the server, and evaluates its {@code $$}
 * version keys against the server version too. So the target is the server's version: a component
 * the server does not know makes CraftEngine reject the item, whatever the clients run.
 *
 * <p>The tables below cover the supported range, {@link #OLDEST} to {@link #NEWEST}. They were
 * extracted from the {@code DataComponentTypes} and {@code ItemType} constants of every paper-api
 * release in that range, not written from memory. A component missing from the tables is one that
 * exists across the whole range (or one Paper does not expose, such as {@code custom_data}), and is
 * always supported. Raise {@link #NEWEST} together with {@code paperLatest} in
 * {@code gradle/libs.versions.toml}; a test fails when the two drift apart.
 */
public final class VersionProfile {

    public static final MinecraftVersion OLDEST = MinecraftVersion.V1_21_4;
    public static final MinecraftVersion NEWEST = MinecraftVersion.parse("26.4.1");

    private static final MinecraftVersion V1_21_5 = MinecraftVersion.parse("1.21.5");
    private static final MinecraftVersion V26_2 = MinecraftVersion.parse("26.2");
    private static final MinecraftVersion V26_3 = MinecraftVersion.parse("26.3");

    /** Components added or removed inside the supported range: key to [since, removedIn). */
    private static final Map<String, Range> COMPONENTS = new ConcurrentHashMap<>();

    static {
        since(V1_21_5,
                "axolotl/variant", "blocks_attacks", "break_sound", "cat/collar", "cat/variant", "chicken/variant",
                "cow/variant", "fox/variant", "frog/variant", "horse/variant", "llama/variant", "mooshroom/variant",
                "painting/variant", "parrot/variant", "pig/variant", "potion_duration_scale", "provides_banner_patterns",
                "provides_trim_material", "rabbit/variant", "salmon/size", "sheep/color", "shulker/color",
                "tooltip_display", "tropical_fish/base_color", "tropical_fish/pattern", "tropical_fish/pattern_color",
                "villager/variant", "weapon", "wolf/collar", "wolf/sound_variant", "wolf/variant");
        // tooltip_display replaced both.
        removedIn(V1_21_5, "hide_additional_tooltip", "hide_tooltip");
        since(MinecraftVersion.V1_21_11,
                "attack_range", "damage_type", "kinetic_weapon", "minimum_attack_charge", "piercing_weapon",
                "use_effects", "zombie_nautilus/variant");
        since(MinecraftVersion.V26_1,
                "cat/sound_variant", "chicken/sound_variant", "cow/sound_variant", "dye", "pig/sound_variant");
        since(V26_2, "sulfur_cube_content");
        since(V26_3,
                "attack_animation", "cushion/color", "interact_animation", "mob_visibility",
                "provides_pottery_pattern", "sign_text_back", "sign_text_front", "villager_food", "waxed");
        removedIn(V26_3, "map_color");
        COMPONENTS.put("minecraft:swing_animation", new Range(MinecraftVersion.V1_21_11, V26_3));
    }

    private static volatile VersionProfile target;

    private final MinecraftVersion version;
    private final Set<String> reported = ConcurrentHashMap.newKeySet();

    private VersionProfile(@NotNull MinecraftVersion version) {
        this.version = version;
    }

    /** The profile conversions write for: the running server's version. */
    @NotNull
    public static VersionProfile target() {
        VersionProfile profile = target;
        if (profile == null) {
            profile = new VersionProfile(MinecraftVersion.getCurrentVersion());
            target = profile;
        }
        return profile;
    }

    /** A profile for any version, regardless of the server. */
    @NotNull
    public static VersionProfile forVersion(@NotNull MinecraftVersion version) {
        return new VersionProfile(version);
    }

    /** Replaces {@link #target()}; {@code null} goes back to the server's version. */
    @VisibleForTesting
    public static void setTarget(@Nullable VersionProfile profile) {
        target = profile;
    }

    @NotNull
    public MinecraftVersion version() {
        return this.version;
    }

    /**
     * Whether a data component exists in this version. {@code key} may be bare ({@code weapon}) or
     * namespaced ({@code minecraft:weapon}). Without a version (unit tests run without a server, so
     * 0.0.0), everything is supported: the tables only ever take components away.
     */
    public boolean supportsComponent(@NotNull String key) {
        if (this.version.getMajor() == 0) return true;
        Range range = COMPONENTS.get(namespaced(key));
        return range == null || range.contains(this.version);
    }

    /**
     * The id of a vanilla item or block in this version. {@code minecraft:chain} became
     * {@code minecraft:iron_chain} in 1.21.9; either name is turned into the one this version knows.
     * The result keeps the input's form: bare stays bare, namespaced stays namespaced.
     */
    @NotNull
    public String vanillaId(@NotNull String id) {
        boolean bare = id.indexOf(':') < 0;
        String key = namespaced(id);
        String mapped = key;
        if (this.version.getMajor() != 0) {
            boolean renamed = this.version.isAtLeast(MinecraftVersion.V1_21_9);
            if (renamed && key.equals("minecraft:chain")) mapped = "minecraft:iron_chain";
            else if (!renamed && key.equals("minecraft:iron_chain")) mapped = "minecraft:chain";
        }
        if (mapped.equals(key)) return id;
        return bare ? mapped.substring("minecraft:".length()) : mapped;
    }

    /**
     * Logs, once per component and profile, that a component was left out because this version
     * does not have it.
     */
    public void reportUnsupportedComponent(@NotNull String key, @NotNull String writer) {
        String namespaced = namespaced(key);
        if (!this.reported.add(namespaced)) return;
        Range range = COMPONENTS.get(namespaced);
        String why = range == null ? "" : range.describe();
        Logger.warn("Component " + namespaced + " left out of converted items: Minecraft " + this.version
                + " does not have it" + why + ". Written by " + writer + ".");
    }

    @NotNull
    private static String namespaced(@NotNull String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        return lower.indexOf(':') < 0 ? "minecraft:" + lower : lower;
    }

    private static void since(MinecraftVersion version, String... keys) {
        for (String key : keys) COMPONENTS.put("minecraft:" + key, new Range(version, null));
    }

    private static void removedIn(MinecraftVersion version, String... keys) {
        for (String key : keys) COMPONENTS.put("minecraft:" + key, new Range(null, version));
    }

    /** Known components with a range, for tests. */
    @VisibleForTesting
    static Set<String> trackedComponents() {
        return COMPONENTS.keySet();
    }

    /** [since, removedIn): either end may be open. */
    private record Range(@Nullable MinecraftVersion since, @Nullable MinecraftVersion removedIn) {
        boolean contains(MinecraftVersion version) {
            return (this.since == null || version.isAtLeast(this.since))
                    && (this.removedIn == null || version.isBefore(this.removedIn));
        }

        String describe() {
            if (this.since != null && this.removedIn != null) {
                return " (it exists from " + this.since + " until " + this.removedIn + ")";
            }
            return this.since != null ? " (added in " + this.since + ")" : " (removed in " + this.removedIn + ")";
        }
    }
}
