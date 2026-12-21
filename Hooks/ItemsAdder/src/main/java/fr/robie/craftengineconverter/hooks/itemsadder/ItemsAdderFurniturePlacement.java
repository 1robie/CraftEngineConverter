package fr.robie.craftengineconverter.hooks.itemsadder;

import fr.robie.craftengineconverter.common.records.FurniturePlacementTarget;
import fr.robie.craftengineconverter.common.utils.ConvertedFurnitureFacing;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.ItemFrame;
import org.jetbrains.annotations.NotNull;

/**
 * Where CraftEngine furniture goes to stand in for a piece of ItemsAdder furniture already in the world, and how it
 * faces, read from the ItemsAdder entity.
 * <p>
 * CraftEngine anchors floor furniture on the floor, ceiling furniture on the ceiling and wall furniture in the middle
 * of the wall face, as ItemsAdder does; it is the entity that sits a little off those points. The yaw is the one that
 * shows the converted model as the entity showed it.
 */
final class ItemsAdderFurniturePlacement {
    static final String GROUND = "ground";
    static final String WALL = "wall";
    static final String CEILING = "ceiling";

    /** An item frame sits this far out from the face it hangs on. */
    private static final double FRAME_HALF_THICKNESS = 1.0 / 32.0;

    private ItemsAdderFurniturePlacement() {
    }

    @NotNull
    static FurniturePlacementTarget of(@NotNull Entity entity, @NotNull String newName) {
        Location location = entity.getLocation().clone();
        String variant;
        float displayYaw;
        if (entity instanceof ItemFrame frame) {
            BlockFace facing = frame.getFacing();
            location.subtract(facing.getModX() * FRAME_HALF_THICKNESS, facing.getModY() * FRAME_HALF_THICKNESS, facing.getModZ() * FRAME_HALF_THICKNESS);
            // The frame turns its item by eighths: on the floor that is the yaw a display shows it at, on the
            // ceiling the same turn mirrored.
            float frameTurn = frame.getRotation().ordinal() * 45f;
            switch (facing) {
                case UP -> {
                    variant = GROUND;
                    displayYaw = frameTurn;
                }
                case DOWN -> {
                    variant = CEILING;
                    displayYaw = -frameTurn;
                }
                default -> {
                    variant = WALL;
                    displayYaw = yawOf(facing);
                }
            }
        } else if (entity instanceof ItemDisplay && Math.abs(Math.abs(location.getPitch()) - 90f) < 1f) {
            // ItemsAdder pitches wall furniture 90 degrees and stands it 0.001 out from the face.
            variant = WALL;
            displayYaw = location.getYaw();
        } else {
            // Floor furniture stands on the block under it; ceiling furniture hangs from the block above.
            boolean onFloor = !location.clone().subtract(0, 0.01, 0).getBlock().isPassable();
            boolean underCeiling = !location.clone().add(0, 0.01, 0).getBlock().isPassable();
            variant = !onFloor && underCeiling ? CEILING : GROUND;
            displayYaw = location.getYaw();
        }

        return ConvertedFurnitureFacing.target(newName, location, variant, displayYaw);
    }

    /** Minecraft's yaw for a horizontal face: south 0, west 90, north 180, east -90. */
    private static float yawOf(BlockFace face) {
        return switch (face) {
            case WEST -> 90f;
            case NORTH -> 180f;
            case EAST -> -90f;
            default -> 0f;
        };
    }
}
