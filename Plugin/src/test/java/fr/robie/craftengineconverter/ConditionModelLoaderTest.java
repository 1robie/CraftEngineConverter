package fr.robie.craftengineconverter;

import com.google.gson.JsonParser;
import fr.robie.craftengineconverter.api.configuration.item.models.ModelConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.models.condition.ConditionModelConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.models.condition.CustomModelDataConditionConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.models.condition.HasComponentConditionConfiguration;
import fr.robie.craftengineconverter.api.configuration.loader.JsonConfigurationAdapter;
import fr.robie.craftengineconverter.api.configuration.loader.models.condition.ConditionModelConfigurationLoader;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A vanilla {@code minecraft:condition} names its test in {@code property}; the loader must keep that test's fields. */
class ConditionModelLoaderTest {

    private static ModelConfiguration load(String json) {
        return new ConditionModelConfigurationLoader()
                .load(JsonConfigurationAdapter.toSection(JsonParser.parseString(json).getAsJsonObject()));
    }

    @Test
    void hasComponentKeepsItsComponentAndVanillaIgnoreDefault() {
        ModelConfiguration config = load("""
                { "type": "minecraft:condition", "property": "minecraft:has_component",
                  "component": "minecraft:dyed_color", "ignore_default": true }
                """);
        HasComponentConditionConfiguration hasComponent = assertInstanceOf(HasComponentConditionConfiguration.class, config);
        assertEquals("minecraft:dyed_color", hasComponent.getComponent());

        YamlConfiguration out = new YamlConfiguration();
        hasComponent.serialize(out);
        assertTrue(out.getBoolean("ignore-default"));
    }

    @Test
    void customModelDataKeepsItsIndex() {
        ModelConfiguration config = load("""
                { "type": "minecraft:condition", "property": "custom_model_data", "index": 2 }
                """);
        assertEquals(2, assertInstanceOf(CustomModelDataConditionConfiguration.class, config).getIndex());
    }

    @Test
    void otherPropertiesStayPlainConditions() {
        ModelConfiguration config = load("""
                { "type": "minecraft:condition", "property": "minecraft:broken" }
                """);
        assertEquals(ConditionModelConfiguration.class, config.getClass());
        assertEquals("minecraft:broken", ((ConditionModelConfiguration) config).getProperty());
    }
}
