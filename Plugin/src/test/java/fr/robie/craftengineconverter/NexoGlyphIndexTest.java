package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.common.records.ImageConversion;
import fr.robie.craftengineconverter.converter.nexo.NexoConverter;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NexoGlyphIndexTest {

    @Test
    void indexIsOneBasedAndWalksRows() {
        assertEquals("0:0", NexoConverter.nexoGridCell("1", 4));
        assertEquals("0:3", NexoConverter.nexoGridCell("4", 4));
        assertEquals("1:0", NexoConverter.nexoGridCell("5", 4));
        assertEquals("2:1", NexoConverter.nexoGridCell("10", 4));
    }

    @Test
    void aRangeUsesItsFirstIndex() {
        assertEquals("1:1", NexoConverter.nexoGridCell("6..8", 4));
    }

    @Test
    void missingOrInvalidIndexFallsBackToTheFirstCell() {
        assertEquals("0:0", NexoConverter.nexoGridCell(null, 4));
        assertEquals("0:0", NexoConverter.nexoGridCell("abc", 4));
        assertEquals("0:0", NexoConverter.nexoGridCell("3", 0));
    }

    @Test
    void aGridGlyphRegistersTheCellItsIndexPointsAt() {
        YamlConfiguration config = new YamlConfiguration();
        ConfigurationSection grid = config.createSection("icons");
        grid.set("rows", 3);
        grid.set("columns", 4);
        grid.set("index", "6");

        assertEquals(new ImageConversion("default:icons", 1, 1), NexoConverter.nexoGlyphConversion("icons", grid, Map.of()));
    }

    @Test
    void aSingleGlyphRegistersTheFirstCell() {
        ConfigurationSection single = new YamlConfiguration().createSection("heart");
        single.set("texture", "nexo:glyph/heart");

        assertEquals(new ImageConversion("default:heart", 0, 0), NexoConverter.nexoGlyphConversion("heart", single, Map.of()));
    }

    @Test
    void aReferenceGlyphRegistersTheReferencedBitmap() {
        YamlConfiguration config = new YamlConfiguration();
        ConfigurationSection grid = config.createSection("icons");
        grid.set("rows", 2);
        grid.set("columns", 3);
        ConfigurationSection ref = config.createSection("sword_icon");
        ref.set("reference", "icons");
        ref.set("index", "5");

        assertEquals(new ImageConversion("default:icons", 1, 1),
                NexoConverter.nexoGlyphConversion("sword_icon", ref, Map.of("icons", grid)));
    }
}
