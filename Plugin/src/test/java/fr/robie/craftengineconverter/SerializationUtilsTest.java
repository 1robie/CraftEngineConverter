package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.configuration.SectionSerializable;
import fr.robie.craftengineconverter.api.utils.ConfigurationSerializationUtils;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SerializationUtilsTest {

    @Test
    void aDottedPathIsWrittenOnceNested() throws Exception {
        SectionSerializable dotted = section -> {
            section.set("x.y", 1);
            section.set("z", 2);
        };
        Map<String, Object> map = ConfigurationSerializationUtils.toMap(dotted);
        assertFalse(map.containsKey("x.y"), "the nested value must not be repeated as a dotted key");

        YamlConfiguration out = new YamlConfiguration();
        out.set("term", map);
        YamlConfiguration reread = new YamlConfiguration();
        reread.loadFromString(out.saveToString());
        assertEquals(1, reread.getInt("term.x.y"));
        assertEquals(2, reread.getInt("term.z"));
        assertEquals(java.util.Set.of("x", "z"), reread.getConfigurationSection("term").getKeys(false));
    }
}
