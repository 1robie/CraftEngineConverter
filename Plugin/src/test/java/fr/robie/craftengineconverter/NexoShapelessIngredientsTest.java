package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.converter.nexo.NexoConverter;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NexoShapelessIngredientsTest {

    private static ConfigurationSection recipe(String yaml) throws Exception {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.loadFromString(yaml);
        return configuration.getConfigurationSection("recipe");
    }

    @Test
    void readsNamedIngredientSections() throws Exception {
        List<ConfigurationSection> ingredients = NexoConverter.shapelessIngredients(recipe("""
                recipe:
                  ingredients:
                    A:
                      minecraft_type: DIAMOND
                    B:
                      nexo_item: ruby
                """));

        assertEquals(2, ingredients.size());
        assertEquals("DIAMOND", ingredients.get(0).getString("minecraft_type"));
        assertEquals("ruby", ingredients.get(1).getString("nexo_item"));
    }

    @Test
    void readsTheListForm() throws Exception {
        List<ConfigurationSection> ingredients = NexoConverter.shapelessIngredients(recipe("""
                recipe:
                  ingredients:
                    - minecraft_type: DIAMOND
                    - tag: minecraft:planks
                """));

        assertEquals(2, ingredients.size());
        assertEquals("DIAMOND", ingredients.get(0).getString("minecraft_type"));
        assertEquals("minecraft:planks", ingredients.get(1).getString("tag"));
    }

    @Test
    void noIngredientsGivesAnEmptyList() throws Exception {
        assertTrue(NexoConverter.shapelessIngredients(recipe("recipe:\n  result:\n    minecraft_type: STONE\n")).isEmpty());
    }
}
