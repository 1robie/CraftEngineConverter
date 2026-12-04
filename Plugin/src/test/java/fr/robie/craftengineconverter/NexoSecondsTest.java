package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.converter.nexo.NexoItemConverter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NexoSecondsTest {

    @Test
    void plainNumbersAreSeconds() {
        assertEquals(2.5, NexoItemConverter.nexoSeconds(2.5, 1));
        assertEquals(3, NexoItemConverter.nexoSeconds(3, 1));
        assertEquals(1.6, NexoItemConverter.nexoSeconds("1.6", 1));
    }

    @Test
    void stringsMayCarryUnits() {
        assertEquals(0.5, NexoItemConverter.nexoSeconds("10t", 1));
        assertEquals(1.5, NexoItemConverter.nexoSeconds("1.5s", 1));
        assertEquals(90, NexoItemConverter.nexoSeconds("1m30s", 1));
    }

    @Test
    void absentOrUnreadableTakesTheFallback() {
        assertEquals(1.6, NexoItemConverter.nexoSeconds(null, 1.6));
        assertEquals(1.6, NexoItemConverter.nexoSeconds("soon", 1.6));
    }
}
