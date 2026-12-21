package fr.robie.craftengineconverter.api.history;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntitySnapshot;
import org.bukkit.entity.Hanging;
import org.jetbrains.annotations.NotNull;

import java.util.Base64;
import java.util.regex.Pattern;

/**
 * How a converted entity is recorded so that a restore can bring it back as it was.
 * <p>
 * Most entities are kept as the SNBT {@link Entity#getAsString()} gives. Paper saves that with {@code includeAll}
 * off, and its block-attached entities (item frames, glow item frames, paintings) then leave out all of their own
 * data: the framed item, the facing, the block they hang on, fixed and invisible. Restored from it, an ItemsAdder
 * frame came back as an empty, visible frame facing south at no block, which dropped off the wall a few seconds
 * later. Those entities are kept instead as Paper's full serialisation, Base64 encoded behind
 * {@link #SERIALIZED_PREFIX}, which keeps everything and upgrades itself across data versions.
 */
public final class EntityNbt {
    /** Marks a record holding Paper's full serialisation rather than SNBT, which always starts with '{'. */
    public static final String SERIALIZED_PREFIX = "paper-entity:";

    /** A hanging entity's SNBT always names its facing; one recorded by getAsString never does. */
    private static final Pattern HANGING_SNBT = Pattern.compile("id:\"minecraft:(?:glow_)?item_frame\"|id:\"minecraft:painting\"");

    private EntityNbt() {
    }

    /** What to record for {@code entity}, read while it is still in the world. */
    @NotNull
    public static String capture(@NotNull Entity entity) {
        if (entity instanceof Hanging) {
            return SERIALIZED_PREFIX + Base64.getEncoder().encodeToString(Bukkit.getUnsafe().serializeEntity(entity));
        }
        return entity.getAsString();
    }

    /**
     * Reads a record back into an entity ready to spawn, without touching the world, so a record the server can no
     * longer read fails before anything it stands for is removed.
     *
     * @throws IllegalArgumentException when the record cannot bring the entity back as it was
     */
    @NotNull
    public static Prepared prepare(@NotNull String nbt, @NotNull World world) {
        if (nbt.startsWith(SERIALIZED_PREFIX)) {
            byte[] data = Base64.getDecoder().decode(nbt.substring(SERIALIZED_PREFIX.length()));
            Entity entity = Bukkit.getUnsafe().deserializeEntity(data, world, false, false);
            return location -> {
                entity.spawnAt(location);
                return entity;
            };
        }
        if (isHangingWithoutItsData(nbt)) {
            throw new IllegalArgumentException("This item frame or painting was recorded without its item, facing and "
                    + "wall (an older build kept it that way): restoring it would only hang an empty frame that falls off");
        }
        EntitySnapshot snapshot = Bukkit.getEntityFactory().createEntitySnapshot(nbt);
        return snapshot::createEntity;
    }

    /** Whether {@code snbt} is an item frame or painting recorded without its own data, as older builds kept them. */
    public static boolean isHangingWithoutItsData(@NotNull String snbt) {
        return HANGING_SNBT.matcher(snbt).find() && !snbt.contains("Facing:") && !snbt.contains("facing:");
    }

    /** An entity read back from its record, to spawn where it stood. */
    @FunctionalInterface
    public interface Prepared {
        @NotNull
        Entity spawn(@NotNull Location location);
    }
}
