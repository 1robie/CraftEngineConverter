package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.converter.nexo.NexoConverter;
import org.junit.jupiter.api.Test;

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
}
