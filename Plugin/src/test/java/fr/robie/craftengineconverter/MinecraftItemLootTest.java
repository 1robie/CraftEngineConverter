package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.utils.loots.MinecraftItemLoot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MinecraftItemLootTest {

    @Test
    void acceptsBareAndNamespacedIdsInAnyCase() {
        assertEquals("minecraft:diamond", new MinecraftItemLoot("DIAMOND", 1, 1, 1f).getItemName());
        assertEquals("minecraft:diamond", new MinecraftItemLoot("minecraft:diamond", 1, 1, 1f).getItemName());
        assertEquals("minecraft:gold_nugget", new MinecraftItemLoot("Minecraft:Gold-Nugget", 1, 1, 1f).getItemName());
    }
}
