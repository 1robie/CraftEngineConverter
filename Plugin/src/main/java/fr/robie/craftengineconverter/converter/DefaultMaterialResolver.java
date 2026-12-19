package fr.robie.craftengineconverter.converter;

import fr.robie.craftengineconverter.api.utils.VersionProfile;
import fr.robie.craftengineconverter.api.configuration.Configuration;
import fr.robie.craftengineconverter.api.configuration.Keys;
import fr.robie.craftengineconverter.api.manager.FileCacheManager;
import fr.robie.messageflow.logger.Logger;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.Locale;

/**
 * Works out which Java item a converted item falls back to when its source config declares no material.
 * <p>
 * The converter's {@code default-material} is either a real material or the sentinel {@code "auto"}. "auto" means
 * "whatever CraftEngine itself uses", so the value comes from the same place CraftEngine reads it.
 *
 * <h2>Precedence</h2>
 * <ol>
 *   <li>The converter's own {@code default-material}, when set to a real material.</li>
 *   <li>{@code item.default-material} from CraftEngine's {@code config.yml}, when that file can be found.</li>
 *   <li>{@code nether_brick}, CraftEngine's built-in default.</li>
 * </ol>
 */
public final class DefaultMaterialResolver {
    private static final Material FALLBACK = Material.NETHER_BRICK;

    private DefaultMaterialResolver() {
        throw new UnsupportedOperationException("DefaultMaterialResolver is a utility class and cannot be instantiated.");
    }

    @NotNull
    public static Material resolve(@Nullable File pluginFolder) {
        Object configured = Configuration.get(Keys.DEFAULT_MATERIAL);
        if (configured instanceof Material material) {
            return material;
        }

        Material fromCraftEngine = readFromCraftEngine(pluginFolder);
        if (fromCraftEngine != null) {
            return fromCraftEngine;
        }
        return FALLBACK;
    }

    // CraftEngine installs alongside this plugin, so its config is a sibling: plugins/CraftEngine/config.yml
    @Nullable
    private static Material readFromCraftEngine(@Nullable File pluginFolder) {
        if (pluginFolder == null) return null;
        File pluginsDir = pluginFolder.getParentFile();
        if (pluginsDir == null) return null;

        File config = new File(pluginsDir, "CraftEngine/config.yml");
        if (!config.isFile()) return null;

        return FileCacheManager.getYamlCache().getEntryFile(config.toPath())
                .map(entry -> parse(entry.getData().getString("item.default-material")))
                .orElse(null);
    }

    @Nullable
    static Material parse(@Nullable String name) {
        if (name == null || name.isBlank()) return null;
        // CraftEngine writes namespaced ids; only the path names a Bukkit Material.
        String value = name.contains(":") ? name.substring(name.indexOf(':') + 1) : name;
        try {
            return Material.valueOf(VersionProfile.target().vanillaId(value.trim()).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            Logger.warn("CraftEngine's item.default-material is '" + name + "', which is not a known material");
            return null;
        }
    }
}
