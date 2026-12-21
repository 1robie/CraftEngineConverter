package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.converter.nexo.NexoItemConverter;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NexoTextureListTest {

    private static ConfigurationSection pack(String yaml) throws Exception {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.loadFromString("Pack:\n" + yaml);
        return configuration.getConfigurationSection("Pack");
    }

    @Test
    void readsAListOfTexturesInOrder() throws Exception {
        assertEquals(List.of("nexo:item/base", "nexo:item/overlay"),
                NexoItemConverter.nexoTextureList(pack("  texture:\n    - nexo:item/base\n    - nexo:item/overlay\n")));
        assertEquals(List.of("a", "b"), NexoItemConverter.nexoTextureList(pack("  textures: [a, b]\n")));
    }

    @Test
    void readsASingleTexture() throws Exception {
        assertEquals(List.of("nexo:item/ruby"), NexoItemConverter.nexoTextureList(pack("  texture: nexo:item/ruby\n")));
    }

    @Test
    void namedTexturesAreNotAList() throws Exception {
        assertTrue(NexoItemConverter.nexoTextureList(pack("  textures:\n    all: nexo:block/ruby\n")).isEmpty());
        assertTrue(NexoItemConverter.nexoTextureList(pack("  model: nexo:item/ruby\n")).isEmpty());
    }
}
