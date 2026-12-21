package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.builder.TimerBuilder;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TimerBuilderTest {

    @Test
    void zeroUnitsAreHiddenUnlessAskedFor() {
        String hidden = new TimerBuilder.Builder(60_000L).maxUnit(TimerBuilder.TimeUnit.MINUTE).build();
        String shown = new TimerBuilder.Builder(60_000L).maxUnit(TimerBuilder.TimeUnit.MINUTE).showZeroValues().build();
        assertFalse(hidden.contains("00"), hidden);
        assertTrue(shown.contains("00"), shown);
        assertEquals(hidden, TimerBuilder.formatTime(60_000L, TimerBuilder.TimeUnit.MINUTE));
    }

    @Test
    void parseTimeReadsDecimalsAndAccentedUnits() {
        assertEquals(5_400_000L, TimerBuilder.parseTime("1.5h"));
        assertEquals(31_536_000_000L, TimerBuilder.parseTime("1 année"));
        assertEquals(90_000L, TimerBuilder.parseTime("1m30s"));
        assertEquals(30_000L, TimerBuilder.parseTime("30"));
    }
}
