package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.converter.nexo.NexoConverter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NexoSoundNameTest {

    @Test
    void dropsTheOggExtension() {
        assertEquals("nexo:music/something", NexoConverter.nexoSoundName("nexo:music/something.ogg"));
    }

    @Test
    void leavesANameWithoutExtensionAlone() {
        assertEquals("nexo:music/something", NexoConverter.nexoSoundName("nexo:music/something"));
        assertEquals("minecraft:block.note_block.bell", NexoConverter.nexoSoundName("minecraft:block.note_block.bell"));
    }
}
