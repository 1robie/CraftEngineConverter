package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.common.BlockStatesMapper;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** ItemsAdder's ids to block states, as ItemsAdder 4.0.18 builds them (itemsadder.m.rz). */
class IABlockStateMappingTest {
    // Ordinals in org.bukkit.Instrument (PIANO, BASS_DRUM, SNARE_DRUM, ...), which cannot load without a server.
    private static final int BASS_DRUM = 1;
    private static final int SNARE_DRUM = 2;

    @Test
    void noteBlockIdsStartAtTheBassDrum() {
        // fairysky:laine_bache_violet is 256 and fairysky:puit 257 in the dev server's cache.
        assertArrayEquals(new int[]{BASS_DRUM, 0, 0}, BlockStatesMapper.itemsAdderNoteBlockState(256));
        assertArrayEquals(new int[]{BASS_DRUM, 1, 0}, BlockStatesMapper.itemsAdderNoteBlockState(257));
        // 25 notes per instrument.
        assertArrayEquals(new int[]{SNARE_DRUM, 0, 0}, BlockStatesMapper.itemsAdderNoteBlockState(281));
    }

    @Test
    void noteBlockIdsArePoweredFrom375BlocksOn() {
        assertArrayEquals(new int[]{BASS_DRUM, 24, 0}, BlockStatesMapper.itemsAdderNoteBlockState(280));
        assertArrayEquals(new int[]{BASS_DRUM, 0, 1}, BlockStatesMapper.itemsAdderNoteBlockState(256 + 375));
    }

    @Test
    void mushroomIdsRunThroughBrownRedAndStem() {
        assertEquals(Material.BROWN_MUSHROOM_BLOCK, BlockStatesMapper.itemsAdderMushroomMaterial(0));
        assertEquals(Material.BROWN_MUSHROOM_BLOCK, BlockStatesMapper.itemsAdderMushroomMaterial(62));
        assertEquals(Material.RED_MUSHROOM_BLOCK, BlockStatesMapper.itemsAdderMushroomMaterial(64));
        assertEquals(Material.MUSHROOM_STEM, BlockStatesMapper.itemsAdderMushroomMaterial(150));
    }
}
