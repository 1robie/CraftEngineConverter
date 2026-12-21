package fr.robie.craftengineconverter.api.configuration.loader.models.condition;

import fr.robie.craftengineconverter.api.configuration.item.models.ModelConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.models.condition.HasComponentConditionConfiguration;
import fr.robie.craftengineconverter.api.configuration.loader.models.AbstractConditionLoader;
import fr.robie.yamllibrary.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Reads a {@code minecraft:condition} whose property is this one; dispatched by {@link ConditionModelConfigurationLoader}. */
public class HasComponentConditionLoader extends AbstractConditionLoader {

    @Override
    public @Nullable ModelConfiguration load(@NotNull ConfigurationSection section) {
        String component = section.getString("component");
        if (component == null) {
            return null;
        }

        // Vanilla writes ignore_default; CraftEngine also accepts the kebab spelling.
        boolean ignoreDefault = section.contains("ignore_default")
                ? section.getBoolean("ignore_default", false)
                : section.getBoolean("ignore-default", false);

        HasComponentConditionConfiguration config = new HasComponentConditionConfiguration(component, ignoreDefault);
        this.loadBranches(config, section);
        return config;
    }
}