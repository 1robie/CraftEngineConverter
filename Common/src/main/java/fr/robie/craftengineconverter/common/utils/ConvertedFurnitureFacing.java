package fr.robie.craftengineconverter.common.utils;

import fr.robie.craftengineconverter.common.records.FurniturePlacementTarget;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.element.ArmorStandFurnitureElementConfig;
import net.momirealms.craftengine.bukkit.entity.furniture.element.ItemDisplayFurnitureElementConfig;
import net.momirealms.craftengine.core.entity.furniture.FurnitureDefinition;
import net.momirealms.craftengine.core.entity.furniture.FurnitureVariant;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Location;
import org.jetbrains.annotations.NotNull;

/** Faces converted furniture so its model shows as the replaced entity showed it. */
public final class ConvertedFurnitureFacing {
    private ConvertedFurnitureFacing() {
    }

    /**
     * The placement that shows furniture {@code furnitureId}'s model at {@code modelYaw}, anchored at {@code anchor}.
     * A converted config turns its model inside the furniture by the element's own yaw, so that comes off. When the
     * furniture has no {@code variant}, any of its variants is used.
     */
    @NotNull
    public static FurniturePlacementTarget target(@NotNull String furnitureId, @NotNull Location anchor, @NotNull String variant, float modelYaw) {
        Location location = anchor.clone();
        FurnitureDefinition definition = CraftEngineFurniture.byId(Key.of(furnitureId));
        FurnitureVariant furnitureVariant = definition == null ? null : definition.getVariant(variant);
        if (furnitureVariant == null && definition != null) {
            furnitureVariant = definition.anyVariant();
        }
        String variantName = furnitureVariant == null ? variant : furnitureVariant.name();
        location.setYaw(modelYaw - (furnitureVariant == null ? 0f : elementYaw(furnitureVariant)));
        location.setPitch(0f);
        return new FurniturePlacementTarget(location, variantName);
    }

    /** The yaw the config gives its first model inside the furniture. */
    private static float elementYaw(FurnitureVariant variant) {
        for (Object element : variant.elementConfigs()) {
            if (element instanceof ItemDisplayFurnitureElementConfig display) {
                return display.yRot;
            }
            if (element instanceof ArmorStandFurnitureElementConfig armorStand) {
                return armorStand.yRot;
            }
        }
        return 0f;
    }
}
