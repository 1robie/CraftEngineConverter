package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.enums.CraftEngineBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static fr.robie.craftengineconverter.api.enums.CraftEngineBlockState.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BlockStateStartTest {

    @AfterEach
    void reset() {
        CraftEngineBlockState.applyStarts(Map.of());
    }

    @Test
    void aChildDeclaredBeforeItsParentStillAddsItsOffset() {
        CraftEngineBlockState.applyStarts(Map.of(LOWER_TRIPWIRE, 5, TRIPWIRE, 3));
        assertEquals(5, LOWER_TRIPWIRE.getStart());
        assertEquals(8, TRIPWIRE.getStart());
        assertEquals(3, TRIPWIRE.getOwnStart());
    }

    @Test
    void offsetsAddUpThroughEveryLevel() {
        CraftEngineBlockState.applyStarts(Map.of(RED_MUSHROOM_BLOCK, 2, MUSHROOM, 1, NOTE_BLOCK, 3, SOLID, 4));
        assertEquals(3, MUSHROOM.getStart());
        assertEquals(10, SOLID.getStart());
    }

    @Test
    void applyingTwiceGivesTheSameStarts() {
        Map<CraftEngineBlockState, Integer> starts = Map.of(WATERLOGGED_LEAVES, 2, LEAVES, 1, HIGHER_TRIPWIRE, 4);
        CraftEngineBlockState.applyStarts(starts);
        CraftEngineBlockState.applyStarts(starts);
        assertEquals(3, LEAVES.getStart());
        assertEquals(4, TRIPWIRE.getStart());
    }
}
