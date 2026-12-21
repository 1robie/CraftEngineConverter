package fr.robie.craftengineconverter.common.records;

import org.bukkit.block.BlockFace;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An ItemsAdder item frame furniture as an older build recorded it, read back well enough to place it again.
 * <p>
 * Those builds kept the frame through {@code Entity#getAsString()}, which loses the framed item, the facing and the
 * block it hangs on. Two things survive: the ItemsAdder furniture id in the entity's persistent data, and where the
 * frame stood. A frame's centre sits 1/32 of a block from the face it hangs on, so the one coordinate that is not a
 * block's middle says which way it faces, and the block it stands in is the one containing that centre.
 *
 * @param furnitureId the ItemsAdder furniture to place again, such as {@code fairysky:wins_1_solo}
 * @param facing      the way the frame faced, as {@code ItemFrame#getFacing()} gives it
 */
public record LegacyItemFrame(@NotNull String furnitureId, int blockX, int blockY, int blockZ, @NotNull BlockFace facing) {
    private static final Pattern FURNITURE_ID = Pattern.compile("\"itemsadder:placeable_entity_item\":\"([^\"]+)\"");
    private static final Pattern IS_FURNITURE = Pattern.compile("\"itemsadder:placeable_behaviour_type\":\"furniture\"");
    private static final Pattern IS_ITEM_FRAME = Pattern.compile("id:\"minecraft:(?:glow_)?item_frame\"");

    /** How far a frame's centre stands from the face it hangs on, as a fraction of its block. */
    private static final double NEAR = 1.0 / 32.0;
    private static final double TOLERANCE = 1.0e-3;

    /**
     * Reads a recorded frame, or null when it is not ItemsAdder furniture in an item frame, or its position does not
     * show a facing.
     */
    @Nullable
    public static LegacyItemFrame parse(@NotNull String snbt, double x, double y, double z) {
        if (!IS_ITEM_FRAME.matcher(snbt).find() || !IS_FURNITURE.matcher(snbt).find()) {
            return null;
        }
        Matcher id = FURNITURE_ID.matcher(snbt);
        if (!id.find()) {
            return null;
        }
        BlockFace facing = facingOf(x, y, z);
        if (facing == null) {
            return null;
        }
        return new LegacyItemFrame(id.group(1), floor(x), floor(y), floor(z), facing);
    }

    /** The face whose axis is the only one off its block's middle, on the side the frame looks out to. */
    @Nullable
    static BlockFace facingOf(double x, double y, double z) {
        BlockFace facing = null;
        BlockFace[][] sides = {{BlockFace.EAST, BlockFace.WEST}, {BlockFace.UP, BlockFace.DOWN}, {BlockFace.SOUTH, BlockFace.NORTH}};
        double[] coordinates = {x, y, z};
        for (int axis = 0; axis < 3; axis++) {
            double fraction = coordinates[axis] - Math.floor(coordinates[axis]);
            BlockFace side;
            if (Math.abs(fraction - NEAR) < TOLERANCE) {
                // Near the low side of its block: it hangs on the block below that side and looks the other way.
                side = sides[axis][0];
            } else if (Math.abs(fraction - (1.0 - NEAR)) < TOLERANCE) {
                side = sides[axis][1];
            } else {
                continue;
            }
            if (facing != null) {
                return null;
            }
            facing = side;
        }
        return facing;
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }
}
