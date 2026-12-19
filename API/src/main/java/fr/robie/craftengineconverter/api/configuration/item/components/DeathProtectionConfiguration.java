package fr.robie.craftengineconverter.api.configuration.item.components;

import fr.robie.craftengineconverter.api.configuration.item.AbstractEffectsConfiguration;
import fr.robie.craftengineconverter.api.utils.item.component.ConsumeEffect;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class DeathProtectionConfiguration extends AbstractEffectsConfiguration {

    private final List<ConsumeEffect> deathEffects;

    public DeathProtectionConfiguration(List<ConsumeEffect> deathEffects) {
        this.deathEffects = deathEffects;
    }

    @Override
    public void serialize(@NotNull YamlConfiguration yamlConfiguration, @NotNull String path, @NotNull ConfigurationSection itemSection, @NotNull String itemId) {
        ConfigurationSection deathProtectionSection = this.getComponentSection(itemSection, "minecraft:death_protection");
        if (deathProtectionSection == null) return;

        if (this.deathEffects == null || this.deathEffects.isEmpty()) {
            deathProtectionSection.set("death_effects", new ArrayList<>());
            return;
        }

        deathProtectionSection.set("death_effects", this.serializeEffects(this.deathEffects));
    }
}