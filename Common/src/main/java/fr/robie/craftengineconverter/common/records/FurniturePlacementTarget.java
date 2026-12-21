package fr.robie.craftengineconverter.common.records;

import org.bukkit.Location;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Where converted furniture goes and how it faces: {@code location} is CraftEngine's anchor and its yaw the furniture's,
 * {@code variant} the placement variant to use ({@code ground}, {@code wall}, {@code ceiling}), or null for any.
 */
public record FurniturePlacementTarget(@NotNull Location location, @Nullable String variant) {
}
