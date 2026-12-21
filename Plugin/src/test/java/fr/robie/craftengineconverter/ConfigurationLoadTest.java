package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.configuration.ConfigFile;
import fr.robie.craftengineconverter.api.configuration.Configuration;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ConfigurationLoadTest {

    @TempDir
    File dir;

    @AfterEach
    void reset() {
        Configuration.reset();
    }

    private static YamlConfiguration yaml(String text) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return yaml;
    }

    @Test
    void anEmptyBarCharacterKeepsTheCurrentOne() throws Exception {
        char progress = Configuration.worldConverterProgressBarOptions.getProgressChar();
        char empty = Configuration.worldConverterProgressBarOptions.getEmptyChar();
        YamlConfiguration config = yaml("""
                progress-bar-options:
                  progress-char: ''
                  empty-char: ''
                """);
        assertDoesNotThrow(() -> Configuration.getInstance()
                .load(ConfigFile.WORLD, config, new File(this.dir, "world-converter.yml")));
        assertEquals(progress, Configuration.worldConverterProgressBarOptions.getProgressChar());
        assertEquals(empty, Configuration.worldConverterProgressBarOptions.getEmptyChar());
    }
}
