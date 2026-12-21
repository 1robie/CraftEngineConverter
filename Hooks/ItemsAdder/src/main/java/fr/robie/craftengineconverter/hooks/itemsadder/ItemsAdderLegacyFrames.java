package fr.robie.craftengineconverter.hooks.itemsadder;

import dev.lone.itemsadder.api.CustomFurniture;
import fr.robie.craftengineconverter.api.history.EntityNbt;
import fr.robie.craftengineconverter.common.records.LegacyItemFrame;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.jetbrains.annotations.NotNull;

/**
 * Places ItemsAdder item frame furniture again from a row an older build recorded without the frame's own data.
 * <p>
 * ItemsAdder is asked for the furniture by its id, so it comes back with the item, the data and the barrier
 * ItemsAdder gives any piece it places. Its API places a frame as if on a floor, facing up; the frame is then turned
 * to the face it hung on. Only call this while ItemsAdder is enabled.
 */
public final class ItemsAdderLegacyFrames {

    private ItemsAdderLegacyFrames() {
    }

    /**
     * Checks the furniture still exists before anything is removed, and returns how to place it.
     *
     * @throws IllegalArgumentException when ItemsAdder no longer has that furniture
     */
    @NotNull
    public static EntityNbt.Prepared prepare(@NotNull LegacyItemFrame frame, @NotNull World world) {
        if (!CustomFurniture.isInRegistry(frame.furnitureId())) {
            throw new IllegalArgumentException("ItemsAdder no longer has the furniture " + frame.furnitureId()
                    + ", so this item frame cannot be placed again");
        }
        return location -> {
            Block block = world.getBlockAt(frame.blockX(), frame.blockY(), frame.blockZ());
            CustomFurniture furniture = CustomFurniture.spawn(frame.furnitureId(), block);
            Entity entity = furniture == null ? null : furniture.getEntity();
            if (entity == null) {
                throw new IllegalStateException("ItemsAdder did not place " + frame.furnitureId() + " at " + block.getLocation());
            }
            if (entity instanceof ItemFrame itemFrame && itemFrame.getFacing() != frame.facing()) {
                itemFrame.setFacingDirection(frame.facing(), true);
            }
            return entity;
        };
    }
}
