package fr.robie.craftengineconverter.api.configuration.item;

import fr.robie.craftengineconverter.api.configuration.item.behavior.block.states.SectionProvider;
import fr.robie.craftengineconverter.api.utils.VersionProfile;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public interface ItemConfigurationSerializable extends SectionProvider {

    void serialize(@NotNull YamlConfiguration yamlConfiguration, @NotNull String path, @NotNull ConfigurationSection itemSection, @NotNull String itemId);

    /**
     * CraftEngine reads everything that shapes the item stack from a {@code data} section on the item; keys placed
     * anywhere else on the item are simply not looked at.
     */
    default ConfigurationSection getDataSection(@NotNull ConfigurationSection itemSection) {
        return this.getOrCreateSection(itemSection, "data");
    }

    /**
     * Raw vanilla data components, which live under {@code data.components}. Anything CraftEngine has no dedicated
     * {@code data} entry for - {@code minecraft:food}, {@code minecraft:consumable} and the rest - goes here.
     */
    default ConfigurationSection getComponentsSection(@NotNull ConfigurationSection itemSection) {
        return this.getOrCreateSection(this.getDataSection(itemSection), "components");
    }

    /**
     * The section of one vanilla component under {@code data.components}, or {@code null} when the
     * Minecraft version being converted for has no such component - CraftEngine would reject the
     * whole item over it. The component is then left out and reported once; nothing, not even an
     * empty {@code components} section, is written. Write every component through this or
     * {@link #setComponent}.
     */
    default @Nullable ConfigurationSection getComponentSection(@NotNull ConfigurationSection itemSection, @NotNull String key) {
        if (!this.supportsComponent(key)) return null;
        return this.getOrCreateSection(this.getComponentsSection(itemSection), key);
    }

    /**
     * Sets a vanilla component written as a single value ({@code minecraft:max_stack_size: 16}).
     * Returns {@code false}, writing nothing, when the version has no such component; see
     * {@link #getComponentSection}.
     */
    default boolean setComponent(@NotNull ConfigurationSection itemSection, @NotNull String key, @NotNull Object value) {
        if (!this.supportsComponent(key)) return false;
        this.getComponentsSection(itemSection).set(key, value);
        return true;
    }

    private boolean supportsComponent(@NotNull String key) {
        VersionProfile profile = VersionProfile.target();
        if (profile.supportsComponent(key)) return true;
        profile.reportUnsupportedComponent(key, this.getClass().getSimpleName());
        return false;
    }
}
