package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.converter.nexo.NexoConverter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NexoItemNamespaceTest {

    @Test
    void keepsAValidFileName() {
        assertEquals("tools", NexoConverter.nexoItemNamespace("tools.yml"));
        assertEquals("my-pack.v2_items", NexoConverter.nexoItemNamespace("my-pack.v2_items.yml"));
    }

    @Test
    void lowercasesAndReplacesInvalidCharacters() {
        assertEquals("furniture", NexoConverter.nexoItemNamespace("Furniture.yml"));
        assertEquals("my_items", NexoConverter.nexoItemNamespace("my items.yml"));
        assertEquals("caf_", NexoConverter.nexoItemNamespace("Caf\u00e9.yml"));
    }
}
