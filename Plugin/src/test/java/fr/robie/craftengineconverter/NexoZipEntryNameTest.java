package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.converter.nexo.NexoConverter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NexoZipEntryNameTest {

    @Test
    void namesStartingWithDotsAreSafe() {
        assertTrue(NexoConverter.isSafeZipEntryName("assets/minecraft/textures/..hidden.png"));
        assertTrue(NexoConverter.isSafeZipEntryName("assets/nexo/models/item/a..b.json"));
        assertTrue(NexoConverter.isSafeZipEntryName("assets/"));
    }

    @Test
    void parentSegmentsAreRejected() {
        assertFalse(NexoConverter.isSafeZipEntryName("../evil.txt"));
        assertFalse(NexoConverter.isSafeZipEntryName("assets/../../evil.txt"));
        assertFalse(NexoConverter.isSafeZipEntryName("assets\\..\\..\\evil.txt"));
        assertFalse(NexoConverter.isSafeZipEntryName("assets/..%2F..%2Fevil.txt"));
        assertFalse(NexoConverter.isSafeZipEntryName(".."));
    }

    @Test
    void absoluteAndEmptyNamesAreRejected() {
        assertFalse(NexoConverter.isSafeZipEntryName("/etc/passwd"));
        assertFalse(NexoConverter.isSafeZipEntryName("C:/Windows/evil.dll"));
        assertFalse(NexoConverter.isSafeZipEntryName("\\\\server\\share\\x"));
        assertFalse(NexoConverter.isSafeZipEntryName(""));
        assertFalse(NexoConverter.isSafeZipEntryName(null));
    }
}
