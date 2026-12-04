package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.converter.nexo.NexoItemConverter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class NexoVectorTest {

    @Test
    void readsNexoStringVectors() {
        assertArrayEquals(new float[]{0f, 1f, 0f}, NexoItemConverter.nexoVector("0,1,0", 0f));
        assertArrayEquals(new float[]{0.5f, 2f, 3f}, NexoItemConverter.nexoVector(" 0.5 , 2,3", 0f));
    }

    @Test
    void padsShortVectorsWithTheDefault() {
        assertArrayEquals(new float[]{2f, 0.5f, 0.5f}, NexoItemConverter.nexoVector("2", 0.5f));
    }

    @Test
    void acceptsListsAndAbsentKeys() {
        assertArrayEquals(new float[]{1f, 2f, 3f}, NexoItemConverter.nexoVector(List.of(1, 2.0, "3"), 0f));
        assertNull(NexoItemConverter.nexoVector(null, 0f));
    }
}
