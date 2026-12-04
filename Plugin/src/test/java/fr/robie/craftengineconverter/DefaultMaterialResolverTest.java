package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.configuration.Configuration;
import fr.robie.craftengineconverter.converter.DefaultMaterialResolver;
import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The shipped config says {@code default-material: "auto"}, which is a string, not a material. Item conversion used
 * to cast it straight to {@link Material}, so every item failed to load with a ClassCastException.
 */
class DefaultMaterialResolverTest {

    @AfterEach
    void reset() {
        Configuration.reset();
    }

    @Test
    void autoWithoutCraftEngineFallsBackToCraftEnginesBuiltInDefault() {
        Configuration.reset();
        assertEquals(Material.NETHER_BRICK, DefaultMaterialResolver.resolve(null));
    }
}
