package fr.robie.craftengineconverter.api.configuration.item.data;

import fr.robie.craftengineconverter.api.configuration.item.ItemConfigurationSerializable;
import fr.robie.craftengineconverter.api.enums.ComponentFlag;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import fr.robie.craftengineconverter.api.utils.VersionProfile;
import org.jetbrains.annotations.NotNull;

import java.util.*;

public class HideTooltipConfiguration implements ItemConfigurationSerializable {
    private final Set<ComponentFlag> flags = new HashSet<>();

    public HideTooltipConfiguration(Collection<ComponentFlag> flags) {
        this.flags.addAll(flags);
    }

    @Override
    public void serialize(@NotNull YamlConfiguration yamlConfiguration, @NotNull String path, @NotNull ConfigurationSection itemSection, @NotNull String itemId) {
        VersionProfile profile = VersionProfile.target();
        List<String> flagNames = new ArrayList<>();
        for (ComponentFlag flag : this.flags) {
            // A component the version does not have cannot be hidden either (map_color is gone in 26.3).
            if (profile.supportsComponent(flag.getKey())) flagNames.add(flag.getKey());
        }
        if (!flagNames.isEmpty()) addHidden(this.getDataSection(itemSection), flagNames);
    }

    /**
     * Adds components to CraftEngine's {@code hide-tooltip} list of a {@code data} section, keeping
     * what is already there. CraftEngine turns the list into whatever the server version uses
     * ({@code tooltip_display} from 1.21.5, per-component tooltip flags before). Names are written
     * bare, as CraftEngine expects.
     */
    public static void addHidden(@NotNull ConfigurationSection dataSection, @NotNull Collection<String> components) {
        java.util.LinkedHashSet<String> hidden = new java.util.LinkedHashSet<>(dataSection.getStringList("hide-tooltip"));
        for (String component : components) {
            hidden.add(component.startsWith("minecraft:") ? component.substring("minecraft:".length()) : component);
        }
        dataSection.set("hide-tooltip", new ArrayList<>(hidden));
    }
}
