package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.utils.PluginVersion;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginVersionTest {

    @Test
    void leadingZerosAreSignificant() {
        assertTrue(PluginVersion.parse("0.0.61").isOlderThan(PluginVersion.parse("0.1.0")));
        assertTrue(PluginVersion.parse("0.1.0").isOlderThan(PluginVersion.parse("1.0")));
        assertTrue(PluginVersion.parse("4.0.18").isNewerThan(PluginVersion.parse("4.0.9")));
    }

    @Test
    void missingSegmentsCountAsZero() {
        PluginVersion shortForm = PluginVersion.parse("1.0");
        PluginVersion longForm = PluginVersion.parse("1.0.0");
        assertTrue(shortForm.isSameAs(longForm));
        assertEquals(shortForm, longForm);
        assertEquals(shortForm.hashCode(), longForm.hashCode());
        assertTrue(PluginVersion.parse("1.0.1").isNewerThan(shortForm));
    }

    @Test
    void suffixesAreIgnored() {
        assertTrue(PluginVersion.parse("2.1.0-SNAPSHOT").isSameAs(PluginVersion.parse("2.1")));
    }
}
