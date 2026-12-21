package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.converter.nexo.NexoConverter;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NexoLanguagesTest {

    private static YamlConfiguration load(String yaml) throws Exception {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.options().pathSeparator('\n');
        configuration.loadFromString(yaml);
        return configuration;
    }

    @Test
    void dottedKeysStayWhole() throws Exception {
        YamlConfiguration config = load("global:\n  chat.greeting: Hi\n  item.nexo.ruby: Ruby\n");
        ConfigurationSection global = config.getConfigurationSection("global");

        assertEquals(Map.of("chat.greeting", "Hi", "item.nexo.ruby", "Ruby"), NexoConverter.nexoTranslations(global));
    }

    @Test
    void nestedKeysAreJoinedWithDots() throws Exception {
        YamlConfiguration config = load("en_us:\n  chat:\n    greeting: Hello\n");
        ConfigurationSection enUs = config.getConfigurationSection("en_us");

        assertEquals(Map.of("chat.greeting", "Hello"), NexoConverter.nexoTranslations(enUs));
    }
}
