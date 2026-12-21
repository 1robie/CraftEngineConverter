package fr.robie.craftengineconverter.converter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackMappingTest {

    private static Converter.PackMapping mapping(String originalPath, String targetPath) {
        return new Converter.PackMapping("ns", originalPath, "target", targetPath, null);
    }

    @Test
    void onlyTheStarIsAWildcard() {
        Converter.PackMapping mapping = mapping("textures/item.v2/*", "textures/items");
        assertTrue(mapping.matches("textures/item.v2/sword.png"));
        // The dot used to match any character.
        assertFalse(mapping.matches("textures/itemXv2/sword.png"));
        assertEquals("textures/items/sword.png", mapping.apply("textures/item.v2/sword.png"));
    }

    @Test
    void regexCharactersInAFolderNameAreLiteral() {
        // "(" used to make the pattern fail to compile.
        Converter.PackMapping mapping = mapping("textures/set (old)+/*", "textures/$1");
        assertTrue(mapping.matches("textures/set (old)+/a.png"));
        assertEquals("textures/a.png", mapping.apply("textures/set (old)+/a.png"));
    }

    @Test
    void aMappingWithoutStarMatchesThePathAndBelow() {
        Converter.PackMapping mapping = mapping("textures/item", "textures/items");
        assertTrue(mapping.matches("textures/item/a.png"));
        assertFalse(mapping.matches("textures/items/a.png"));
        assertEquals("textures/items/a.png", mapping.apply("textures/item/a.png"));
    }
}
