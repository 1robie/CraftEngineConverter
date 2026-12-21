package fr.robie.craftengineconverter.hooks.itemsadder;

import fr.robie.craftengineconverter.common.records.FurniturePlacementTarget;
import dev.lone.itemsadder.api.CustomFurniture;
import dev.lone.itemsadder.api.Events.FurnitureInteractEvent;
import fr.robie.craftengineconverter.api.configuration.Configuration;
import fr.robie.craftengineconverter.api.configuration.Keys;
import fr.robie.craftengineconverter.api.enums.Plugins;
import fr.robie.craftengineconverter.api.history.EntityNbt;
import fr.robie.craftengineconverter.common.CraftEngineConverterPlugin;
import fr.robie.craftengineconverter.common.converter.FurnitureConverter;
import fr.robie.craftengineconverter.common.permission.Permission;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.ItemFrame;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;

public class ItemsAdderFurnitureConverter extends FurnitureConverter implements Listener {

    public ItemsAdderFurnitureConverter(CraftEngineConverterPlugin plugin) {
        super(plugin, Plugins.ITEMS_ADDER);
    }

    @EventHandler
    public void onItemsAdderFurnitureInteract(FurnitureInteractEvent event) {
        if (!Configuration.get(Keys.ITEMS_ADDER_FURNITURE_INTERACTION_CONVERSION) || !event.getPlayer().hasPermission(Permission.ITEMSADDER_FURNITURE_INTERACT_CONVERSION.asPermission())) {
            return;
        }
        String namespacedID = event.getNamespacedID();
        String newName = this.getNewName(namespacedID);
        if (newName == null || !this.isRegistered(newName)) {
            return;
        }
        Entity bukkitEntity = event.getBukkitEntity();
        // Both have to be read before the entity goes away: the snapshot is what makes the conversion restorable.
        Location location = bukkitEntity.getLocation();
        String entityNBT = EntityNbt.capture(bukkitEntity);
        FurniturePlacementTarget target = ItemsAdderFurniturePlacement.of(bukkitEntity, newName);
        CustomFurniture.remove(bukkitEntity, false);
        this.placeFurniture(newName, target, location, entityNBT);
        event.setCancelled(true);
        this.propagateFrom(location);
    }

    @Override
    protected FurniturePlacementTarget placementFor(String newName, @Nullable Entity entity, Location fallback) {
        return entity == null ? super.placementFor(newName, null, fallback) : ItemsAdderFurniturePlacement.of(entity, newName);
    }

    @Override
    public boolean isFurnitureAt(Location location) {
        return this.getFurnitureEntityAt(location) != null;
    }

    @Override
    public String getNewNameForFurniture(Location location) {
        Entity furnitureEntity = this.getFurnitureEntityAt(location);
        return furnitureEntity == null ? null : this.getNewNameForFurniture(furnitureEntity, location);
    }

    @Override
    @Nullable
    protected String getNewNameForFurniture(Entity entity, Location location) {
        CustomFurniture customFurniture = CustomFurniture.byAlreadySpawned(entity);
        return customFurniture == null ? null : this.getNewName(customFurniture.getNamespacedID());
    }

    @Override
    protected boolean removeFurniture(Entity entity, Location location) {
        CustomFurniture.remove(entity, false);
        return true;
    }

    @Override
    @Nullable
    public Entity getFurnitureEntityAt(Location location) {
        Collection<Entity> entities = location.getNearbyEntities(
                FURNITURE_SEARCH_RADIUS, FURNITURE_SEARCH_RADIUS, FURNITURE_SEARCH_RADIUS);
        return nearest(location, entities, entity ->
                (entity instanceof ItemFrame || entity instanceof ItemDisplay || entity instanceof ArmorStand)
                        && CustomFurniture.byAlreadySpawned(entity) != null);
    }

    @Override
    public boolean removeFurnitureAt(Location location) {
        Entity furnitureEntity = this.getFurnitureEntityAt(location);
        return furnitureEntity != null && this.removeFurniture(furnitureEntity, location);
    }
}
