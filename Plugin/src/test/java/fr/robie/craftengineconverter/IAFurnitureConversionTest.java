package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.enums.Plugins;
import fr.robie.craftengineconverter.converter.Converter;
import fr.robie.craftengineconverter.converter.itemsadder.IAItemsConverter;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** ItemsAdder furniture run through the real converter, read back as the CraftEngine YAML it writes. */
class IAFurnitureConversionTest {

    private static Converter converter() {
        return new Converter(null, "test", Plugins.ITEMS_ADDER) {
            @Override public org.bukkit.Material getDefaultMaterial() { return org.bukkit.Material.PAPER; }
            @Override public CompletableFuture<Void> convertItems(boolean async, Optional<Player> player) { return null; }
            @Override public CompletableFuture<Void> convertEmojis(boolean async, Optional<Player> player) { return null; }
            @Override public CompletableFuture<Void> convertImages(boolean async, Optional<Player> player) { return null; }
            @Override public CompletableFuture<Void> convertLanguages(boolean async, Optional<Player> player) { return null; }
            @Override public CompletableFuture<Void> convertSounds(boolean async, Optional<Player> player) { return null; }
            @Override public CompletableFuture<Void> convertRecipes(boolean async, Optional<Player> player) { return null; }
            @Override public CompletableFuture<Void> convertPack(boolean async, Optional<Player> player) { return null; }
        };
    }

    static ConfigurationSection convert(String iaYaml) throws Exception {
        YamlConfiguration ia = new YamlConfiguration();
        ia.loadFromString(iaYaml);
        ConfigurationSection item = ia.getConfigurationSection("item");
        // As IAConverter does: the item converter's file is the output config, whose path separator it changes;
        // the ItemsAdder section comes from its own file.
        IAItemsConverter itemConverter = new IAItemsConverter("test:item", converter(), new YamlConfiguration(), item, "test", "item");
        itemConverter.convertOther();

        YamlConfiguration out = new YamlConfiguration();
        ConfigurationSection itemSection = out.createSection("items.test:item");
        itemConverter.getCraftEngineItemsConfiguration().serialize(out, "items.test:item", itemSection);
        return itemSection;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(ConfigurationSection item, String placement, String key) {
        return (List<Map<String, Object>>) item.getList("behavior.furniture.placement." + placement + "." + key);
    }

    private static List<Object> positions(ConfigurationSection item, String placement) {
        return list(item, placement, "hitboxes").stream().map(hitbox -> hitbox.get("position")).toList();
    }

    @Test
    void aTwoWideTableFillsItsOwnBlockAndTheOneBeside() throws Exception {
        // A real ItemsAdder config: item frame furniture, migrated by ItemsAdder to an item display, which turns
        // width_offset -0.5 into 0.5. ItemsAdder then fills the furniture's block and the one beside it.
        ConfigurationSection item = convert("""
                item:
                  behaviours:
                    furniture:
                      entity: item_frame
                      small: false
                      solid: true
                      fixed_rotation: false
                      placeable_on:
                        floor: true
                        ceiling: false
                        walls: false
                      opposite_direction: false
                      hitbox:
                        width: 2
                        width_offset: -0.5
                """);
        assertEquals(List.of("0.0,0.0,0.0", "1.0,0.0,0.0"), positions(item, "ground"),
                "whole blocks from the middle of the furniture's block, not two half-block cells either side of it");
        assertEquals("CENTER", item.getString("behavior.furniture.placement.ground.rules.alignment"));
        assertFalse(list(item, "ground", "elements").getFirst().containsKey("translation"),
                "ItemsAdder lifts the model by nothing but its configured translation");
    }

    @Test
    void aOneBlockChairStandsOnTheFloor() throws Exception {
        ConfigurationSection item = convert("""
                item:
                  behaviours:
                    furniture:
                      entity: item_display
                      solid: true
                      placeable_on:
                        floor: true
                        ceiling: false
                        walls: false
                """);
        assertEquals(List.of("0.0,0.0,0.0"), positions(item, "ground"));
        assertFalse(list(item, "ground", "elements").getFirst().containsKey("translation"),
                "half a block of lift put one-block furniture half a block in the air");
    }

    @Test
    void wallFurnitureKeepsItsBoxUpright() throws Exception {
        ConfigurationSection item = convert("""
                item:
                  behaviours:
                    furniture:
                      entity: item_display
                      solid: true
                      placeable_on:
                        floor: false
                        ceiling: false
                        walls: true
                """);
        // ItemsAdder stands it half a block up the face and 0.001 out; its grid then reaches the block in front of
        // the wall, one up.
        assertEquals(List.of("0.0,0.5,0.5"), positions(item, "wall"));
        assertEquals(90f, list(item, "wall", "elements").getFirst().get("pitch"));
    }

    @Test
    void gridCellsWalkLikeItemsAdder() {
        assertEquals(List.of(0.0, 1.0), IAItemsConverter.gridCells(-0.5, 1.5, 0.5, 0.5));
        assertEquals(List.of(0.0), IAItemsConverter.gridCells(-0.5, 0.5, 0.5, 0.5));
        assertEquals(List.of(), IAItemsConverter.gridCells(-0.25, 0.25, 0.5, 0.5), "too small to reach a block");
    }
}
