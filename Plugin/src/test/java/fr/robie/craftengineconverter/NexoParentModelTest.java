package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.converter.nexo.NexoItemConverter;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class NexoParentModelTest {

    private static ConfigurationSection pack(String yaml) throws Exception {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.loadFromString("Pack:\n" + yaml);
        return configuration.getConfigurationSection("Pack");
    }

    @Test
    void dropsTheMinecraftNamespace() throws Exception {
        assertEquals("item/generated", NexoItemConverter.nexoParentModel(pack("  parent_model: minecraft:item/generated\n")));
        assertEquals("block/cube_all", NexoItemConverter.nexoParentModel(pack("  parent_model: block/cube_all\n")));
    }

    @Test
    void fallsBackToParent() throws Exception {
        assertEquals("item/handheld", NexoItemConverter.nexoParentModel(pack("  parent: minecraft:item/handheld\n")));
        assertEquals("item/generated", NexoItemConverter.nexoParentModel(pack("  parent_model: item/generated\n  parent: item/handheld\n")));
    }

    @Test
    void noParentIsNull() throws Exception {
        assertNull(NexoItemConverter.nexoParentModel(pack("  texture: nexo:item/ruby\n")));
    }
}
