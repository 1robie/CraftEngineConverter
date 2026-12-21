package fr.robie.craftengineconverter.hooks.itemsadder;

import dev.lone.itemsadder.api.CustomFurniture;
import fr.robie.craftengineconverter.api.configuration.Configuration;
import fr.robie.craftengineconverter.api.configuration.Keys;
import fr.robie.craftengineconverter.api.enums.Plugins;
import fr.robie.craftengineconverter.common.CraftEngineConverterPlugin;
import fr.robie.craftengineconverter.common.CraftEnginePlacementTracker;
import fr.robie.craftengineconverter.common.PluginNameMapper;
import fr.robie.craftengineconverter.common.converter.FurnitureConverter;
import fr.robie.craftengineconverter.common.converter.WorldConverter;
import fr.robie.craftengineconverter.common.records.FurniturePlacementTarget;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

public class ItemsAdderWorldConverter implements WorldConverter {
    private final PluginNameMapper nameMapper;
    private final CraftEnginePlacementTracker placementTracker;

    public ItemsAdderWorldConverter(CraftEngineConverterPlugin plugin) {
        this.nameMapper = PluginNameMapper.getInstance();
        this.placementTracker = plugin.getPlacementTracker();
    }

    @Override
    public boolean convertEntity(@NotNull Entity entity) {
        if (Configuration.get(Keys.ITEMS_ADDER_CHUNK_LOAD_CONVERSION)) {
            PersistentDataContainer persistentDataContainer = entity.getPersistentDataContainer();
            for (NamespacedKey key : persistentDataContainer.getKeys()) {
                if (key.asString().equalsIgnoreCase("itemsadder:placeable_entity_item")){
                    String itemID = persistentDataContainer.get(key, PersistentDataType.STRING);
                    String newName = this.nameMapper.getNewName(Plugins.ITEMS_ADDER, itemID);
                    // Without the registration check the entity would be removed and nothing would replace it.
                    if (newName == null || !FurnitureConverter.isRegisteredStatic(newName)) {
                        return false;
                    }
                    FurniturePlacementTarget target = ItemsAdderFurniturePlacement.of(entity, newName);
                    removeFurnitureEntity(entity);
                    this.placementTracker.placeFurniture(newName, target.location(), target.variant());
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Removes the furniture as the interaction path does, through ItemsAdder, so the barrier and light blocks it
     * placed go with it; a bare entity.remove() left them standing where the furniture was. Without ItemsAdder
     * running, or when it does not take the entity, the entity alone is removed.
     */
    private static void removeFurnitureEntity(Entity entity) {
        if (Plugins.ITEMS_ADDER.isEnabled()) {
            try {
                CustomFurniture.remove(entity, false);
            } catch (RuntimeException ignored) {
                // Not furniture ItemsAdder still knows: fall through to the bare removal.
            }
        }
        if (entity.isValid()) {
            entity.remove();
        }
    }

    @Override
    public @NotNull Plugins getPlugin() {
        return Plugins.ITEMS_ADDER;
    }
}
