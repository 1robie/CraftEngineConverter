package fr.robie.craftengineconverter.api.configuration.item.components;

import fr.robie.craftengineconverter.api.configuration.item.ItemConfigurationSerializable;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.data.HideTooltipConfiguration;
import fr.robie.craftengineconverter.api.utils.VersionProfile;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public class TooltipDisplayConfiguration implements ItemConfigurationSerializable {
    private final List<String> hiddenComponents;

    public TooltipDisplayConfiguration(@NotNull List<String> hiddenComponents) {
        this.hiddenComponents = hiddenComponents;
    }

    @Override
    public void serialize(@NotNull YamlConfiguration yamlConfiguration, @NotNull String path, @NotNull ConfigurationSection itemSection, @NotNull String itemId) {
        VersionProfile profile = VersionProfile.target();
        // A component the version does not have cannot be hidden either (map_color is gone in 26.3).
        List<String> hidden = this.hiddenComponents.stream().filter(profile::supportsComponent).toList();
        if (hidden.isEmpty()) {
            return;
        }
        if (!profile.supportsComponent("minecraft:tooltip_display")) {
            // Before 1.21.5: let CraftEngine hide them the way that version does.
            HideTooltipConfiguration.addHidden(this.getDataSection(itemSection), hidden);
            return;
        }
        ConfigurationSection tooltipDisplayComponent = this.getComponentSection(itemSection, "minecraft:tooltip_display");
        if (tooltipDisplayComponent == null) return;
        tooltipDisplayComponent.set("hidden_components", hidden);
    }
}
