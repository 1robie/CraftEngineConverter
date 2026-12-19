package fr.robie.craftengineconverter.api.configuration.item.components;

import fr.robie.craftengineconverter.api.configuration.item.ItemConfigurationSerializable;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import fr.robie.craftengineconverter.api.utils.VersionProfile;
import org.jetbrains.annotations.NotNull;

public class HideTooltipDisplayConfiguration implements ItemConfigurationSerializable {
    private final boolean hideTooltip;

    public HideTooltipDisplayConfiguration(boolean hideTooltip) {
        this.hideTooltip = hideTooltip;
    }

    @Override
    public void serialize(@NotNull YamlConfiguration yamlConfiguration, @NotNull String path, @NotNull ConfigurationSection itemSection, @NotNull String itemId) {
        if (!VersionProfile.target().supportsComponent("minecraft:tooltip_display")) {
            // Before 1.21.5 the whole tooltip is hidden by a component of its own.
            if (this.hideTooltip) this.getComponentSection(itemSection, "minecraft:hide_tooltip");
            return;
        }
        ConfigurationSection tooltipDisplay = this.getComponentSection(itemSection, "minecraft:tooltip_display");
        if (tooltipDisplay == null) return;
        tooltipDisplay.set("hide_tooltip", this.hideTooltip);
    }
}
