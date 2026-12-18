package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.common.utils.enums.nexo.NexoMinimalType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NexoMinimalTypeTest {

    @Test
    void higherTiersAlsoMine() {
        List<String> tools = NexoMinimalType.IRON.getCorrectTools();
        assertTrue(tools.contains("minecraft:iron_pickaxe"));
        assertTrue(tools.contains("minecraft:diamond_pickaxe"));
        assertTrue(tools.contains("minecraft:netherite_pickaxe"));
        assertFalse(tools.contains("minecraft:stone_pickaxe"));
        assertFalse(tools.contains("minecraft:golden_pickaxe"));
    }

    @Test
    void woodenTierIncludesEveryTierAndTheWoodAliasMatchesIt() {
        assertEquals(6 * 5, NexoMinimalType.WOODEN.getCorrectTools().size());
        assertEquals(NexoMinimalType.WOODEN.getCorrectTools(), NexoMinimalType.WOOD.getCorrectTools());
        assertTrue(NexoMinimalType.STONE.getCorrectTools().contains("minecraft:stone_shovel"));
        assertFalse(NexoMinimalType.STONE.getCorrectTools().contains("minecraft:wooden_shovel"));
    }
}
