package fr.robie.craftengineconverter.common.records;

import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class LegacyItemFrameTest {
    /** As an older build recorded an ItemsAdder frame on a test server: the frame's own data is gone. */
    private static final String RECORDED = "{Air:300s,Bukkit.updateLevel:2,BukkitValues:{\"itemsadder:placeable_behaviour_type\":\"furniture\","
            + "\"itemsadder:placeable_entity_item\":\"fairysky:wins_1_solo\"},CustomName:{extra:[\"ItemsAdder_furniture\"],text:\"\"},"
            + "Fire:0s,Invulnerable:0b,Motion:[0.0d,0.0d,0.0d],OnGround:0b,PortalCooldown:0,Rotation:[90.0f,0.0f],"
            + "fall_distance:0.0d,id:\"minecraft:item_frame\"}";

    @Test
    void readsTheFurnitureAndWhereTheRecordedFrameHung() {
        // Recorded at x -59.03125: the far side of block -60, so it hung on the block east of it and looked west,
        // which its recorded yaw of 90 agrees with.
        LegacyItemFrame frame = LegacyItemFrame.parse(RECORDED, -59.03125, 103.5, 51.5);
        assertNotNull(frame);
        assertEquals("fairysky:wins_1_solo", frame.furnitureId());
        assertEquals(BlockFace.WEST, frame.facing());
        assertEquals(-60, frame.blockX());
        assertEquals(103, frame.blockY());
        assertEquals(51, frame.blockZ());
    }

    @Test
    void readsEveryFacingFromWhereMinecraftPutsTheFrame() {
        // Minecraft centres a frame on its block, moved 0.46875 back towards the face it hangs on.
        for (BlockFace facing : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN}) {
            int bx = -7, by = 64, bz = 12;
            double x = bx + 0.5 - 0.46875 * facing.getModX();
            double y = by + 0.5 - 0.46875 * facing.getModY();
            double z = bz + 0.5 - 0.46875 * facing.getModZ();
            LegacyItemFrame frame = LegacyItemFrame.parse(RECORDED, x, y, z);
            assertNotNull(frame, facing.name());
            assertEquals(facing, frame.facing());
            assertEquals(bx, frame.blockX(), facing.name());
            assertEquals(by, frame.blockY(), facing.name());
            assertEquals(bz, frame.blockZ(), facing.name());
        }
    }

    @Test
    void leavesAloneWhatItCannotPlaceAgain() {
        // In a block's middle on every axis: no facing to read.
        assertNull(LegacyItemFrame.parse(RECORDED, 0.5, 64.5, 0.5));
        // Not ItemsAdder furniture.
        assertNull(LegacyItemFrame.parse("{id:\"minecraft:item_frame\"}", -59.03125, 103.5, 51.5));
        // Not a frame.
        assertNull(LegacyItemFrame.parse(RECORDED.replace("minecraft:item_frame", "minecraft:item_display"), -59.03125, 103.5, 51.5));
    }
}
