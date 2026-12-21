package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.configuration.item.behavior.block.BlockSettings;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BlockSettingsTagsTest {

    @Test
    void severalTagsCanBeAdded() {
        BlockSettings settings = new BlockSettings("test:block");
        settings.addTag("minecraft:beacon_base_blocks");
        settings.addTag("minecraft:mineable/pickaxe");
        settings.addTag("minecraft:mineable/pickaxe");
        assertEquals(List.of("minecraft:beacon_base_blocks", "minecraft:mineable/pickaxe"), settings.getTags());
    }

    @Test
    void tagsSetFromAnImmutableListStayAppendable() {
        BlockSettings settings = new BlockSettings("test:block");
        settings.setTags(List.of("minecraft:beacon_base_blocks"));
        settings.addTag("minecraft:mineable/axe");
        assertEquals(List.of("minecraft:beacon_base_blocks", "minecraft:mineable/axe"), settings.getTags());
    }
}
