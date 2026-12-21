package fr.robie.craftengineconverter.api.configuration.loader.models.condition;

import fr.robie.craftengineconverter.api.annotations.AutoModelConfigurationLoader;
import fr.robie.craftengineconverter.api.configuration.item.models.ModelConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.models.condition.ConditionModelConfiguration;
import fr.robie.craftengineconverter.api.configuration.loader.models.AbstractConditionLoader;
import fr.robie.yamllibrary.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;

@AutoModelConfigurationLoader({"condition", "minecraft:condition"})
public class ConditionModelConfigurationLoader extends AbstractConditionLoader {

    /**
     * The properties that carry fields of their own, keyed without namespace.
     * <p>
     * Vanilla has one model type, {@code minecraft:condition}, and puts the kind of test in {@code property}. These
     * were registered as model types of their own, which nothing ever names, so a condition on a component, a
     * custom model data flag or a keybind lost its fields and kept only the bare property.
     */
    private static final Map<String, AbstractConditionLoader> PROPERTY_LOADERS = Map.of(
            "component", new ComponentConditionLoader(),
            "custom_model_data", new CustomModelDataConditionLoader(),
            "has_component", new HasComponentConditionLoader(),
            "keybind_down", new KeybindDownConditionLoader());

    @Override
    public @Nullable ModelConfiguration load(@NotNull ConfigurationSection section) {
        String property = section.getString("property");
        if (property == null) {
            return null;
        }

        int colon = property.indexOf(':');
        String bareProperty = (colon < 0 ? property : property.substring(colon + 1)).toLowerCase(Locale.ROOT);
        AbstractConditionLoader propertyLoader = PROPERTY_LOADERS.get(bareProperty);
        if (propertyLoader != null) {
            return propertyLoader.load(section);
        }

        ConditionModelConfiguration config = new ConditionModelConfiguration(property);
        this.loadBranches(config, section);
        return config;
    }
}