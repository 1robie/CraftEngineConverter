package fr.robie.craftengineconverter.converter.itemsadder;

import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IARecipeIdTest {

    @Test
    void aReusedRecipeIdGetsItsTypeInsteadOfOverwritingTheFirst() {
        ConfigurationSection recipes = new YamlConfiguration().createSection("recipes");
        assertEquals("test:sword", IAConverter.uniqueRecipeId(recipes, "test:sword", "crafting_table", "f.yml"));
        recipes.createSection("test:sword");

        assertEquals("test:sword_smithing", IAConverter.uniqueRecipeId(recipes, "test:sword", "smithing", "f.yml"));
        recipes.createSection("test:sword_smithing");
        assertEquals("test:sword_smithing_2", IAConverter.uniqueRecipeId(recipes, "test:sword", "smithing", "f.yml"));
    }
}
