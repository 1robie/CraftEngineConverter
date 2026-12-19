package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.utils.MinecraftVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinecraftVersionTest {

    @ParameterizedTest
    @CsvSource({
            // Plain ids, as ServerBuildInfo#minecraftVersionId() returns them.
            "1.21.4, 1, 21, 4",
            "1.21.11, 1, 21, 11",
            "26.1, 26, 1, 0",
            "26.4.1, 26, 4, 1",
            "26.0.1, 26, 0, 1",
            // Bukkit versions, before and after the 26.x format change.
            "1.21.4-R0.1-SNAPSHOT, 1, 21, 4",
            "26.1.2.build.74-stable, 26, 1, 2",
            "26.1.build.3-alpha, 26, 1, 0",
    })
    void parsesBothNumberingSchemes(String raw, int major, int minor, int patch) {
        MinecraftVersion version = MinecraftVersion.parse(raw);
        assertEquals(major, version.getMajor());
        assertEquals(minor, version.getMinor());
        assertEquals(patch, version.getPatch());
    }

    @Test
    void yearBasedVersionsSortAfterEveryOneDotX() {
        MinecraftVersion latest = MinecraftVersion.parse("26.4.1");
        assertTrue(latest.isAfter(MinecraftVersion.V1_21_11));
        assertTrue(latest.isAfter(MinecraftVersion.V26_1));
        assertTrue(MinecraftVersion.V1_21_4.isBefore(MinecraftVersion.V1_21_9));
        assertTrue(MinecraftVersion.parse("1.21.8").isBefore(MinecraftVersion.V1_21_9));
        assertTrue(MinecraftVersion.parse("1.21.10").isAfter(MinecraftVersion.V1_21_9));
    }

    @Test
    void blankIsZero() {
        assertEquals(MinecraftVersion.parse("0.0.0"), MinecraftVersion.parse(null));
        assertEquals(MinecraftVersion.parse("0.0.0"), MinecraftVersion.parse(" "));
    }
}
