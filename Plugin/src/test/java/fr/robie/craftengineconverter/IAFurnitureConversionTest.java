package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.enums.Plugins;
import fr.robie.craftengineconverter.converter.Converter;
import fr.robie.craftengineconverter.converter.itemsadder.IAItemsConverter;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** ItemsAdder furniture run through the real converter, read back as the CraftEngine YAML it writes. */
class IAFurnitureConversionTest {

    private static Converter converter() {
        return new Converter(null, "test", Plugins.ITEMS_ADDER) {
            @Override public org.bukkit.@NonNull Material getDefaultMaterial() { return org.bukkit.Material.PAPER; }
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
        // A real ItemsAdder config: item frame furniture, which ItemsAdder fills the furniture's block and the one
        // beside it for. Checked in game (fairysky:bench): the second barrier is on the furniture's left.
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
        assertEquals(List.of("0.0,0.0,0.0", "-1.0,0.0,0.0"), positions(item, "ground"),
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
        // ItemsAdder starts the box half a block below the middle of the face it hangs on: the block in front of
        // the wall, level with it (checked in game with fairysky:vitre_bank).
        assertEquals(List.of("0.0,-0.5,0.5"), positions(item, "wall"));
        assertEquals(90f, list(item, "wall", "elements").getFirst().get("pitch"));
    }

    @Test
    void anItemDisplayBenchPutsItsSecondBlockOppositeTheFrameBench() throws Exception {
        // fairysky:golden_bench and fairysky:bench share their box. Checked in game: the display's hitboxes turn half
        // with its yaw, so its second block lands on the other side of the furniture's block from the frame's.
        String box = """
                      solid: true
                      fixed_rotation: true
                      placeable_on:
                        floor: true
                        ceiling: false
                        walls: false
                      hitbox:
                        width: 2
                        width_offset: -0.5
                """;
        ConfigurationSection display = convert("item:\n  behaviours:\n    furniture:\n      entity: item_display\n" + box);
        ConfigurationSection frame = convert("item:\n  behaviours:\n    furniture:\n      entity: item_frame\n" + box);
        assertEquals(List.of("0.0,0.0,0.0", "-1.0,0.0,0.0"), positions(frame, "ground"));
        assertEquals(List.of("0.0,0.0,0.0", "1.0,0.0,0.0"), positions(display, "ground"));
    }

    @Test
    void aWalkThroughWallBoxSitsInFrontOfTheWall() throws Exception {
        // fairysky:barriere_gold: one block, not solid, on a wall: level with the face's middle, out in front.
        ConfigurationSection item = convert("""
                item:
                  behaviours:
                    furniture:
                      entity: item_display
                      solid: false
                      placeable_on:
                        floor: false
                        ceiling: false
                        walls: true
                """);
        Map<String, Object> hitbox = list(item, "wall", "hitboxes").getFirst();
        assertEquals("interaction", hitbox.get("type"));
        assertEquals("0.0,-0.5,0.5", hitbox.get("position"));
    }

    @Test
    void aWideWalkThroughBoxIsOneInteractionBoxPerBlock() throws Exception {
        // fairysky:fairy_flag: 2 wide, not solid. One interaction box 2 wide would be 2x2, CraftEngine's being square.
        ConfigurationSection item = convert("""
                item:
                  behaviours:
                    furniture:
                      entity: item_frame
                      solid: false
                      placeable_on:
                        floor: true
                        ceiling: false
                        walls: false
                      hitbox:
                        width: 2
                        width_offset: -0.5
                """);
        List<Map<String, Object>> hitboxes = list(item, "ground", "hitboxes");
        assertEquals(List.of("0.0,0.0,0.0", "-1.0,0.0,0.0"), positions(item, "ground"));
        // A width of 1 is CraftEngine's default and is left out.
        hitboxes.forEach(hitbox -> assertEquals(1.0,
                ((Number) hitbox.getOrDefault("width", 1.0)).doubleValue(), 1e-6));
    }

    @Test
    void aRealArmorStandBenchStandsOverItsOtherBlock() throws Exception {
        // fairysky:cec_test_bench_armor_stand: width_offset -0.5. Checked in game, the model stays on its block.
        ConfigurationSection item = convert("""
                item:
                  behaviours:
                    furniture:
                      entity: armor_stand
                      solid: true
                      placeable_on:
                        floor: true
                        ceiling: false
                        walls: false
                      hitbox:
                        width: 2
                        width_offset: -0.5
                """);
        assertEquals(List.of("-1.0,0.0,0.0", "0.0,0.0,0.0"), positions(item, "ground"));
        Object translation = list(item, "ground", "elements").getFirst().get("translation");
        assertEquals("0.0", translation.toString().split(",")[0], "translation " + translation);
    }

    @Test
    void aGlowItemFrameLightsItsItemFully() throws Exception {
        ConfigurationSection item = convert("""
                item:
                  behaviours:
                    furniture:
                      entity: glow_item_frame
                      placeable_on:
                        floor: true
                        ceiling: false
                        walls: false
                """);
        assertEquals(java.util.Map.of("block-light", 15, "sky-light", 15),
                list(item, "ground", "elements").getFirst().get("brightness"));
    }

    @Test
    void sitAllSolidBlocksPutsASeatOnEveryBlock() throws Exception {
        // fairysky:public_fairy_benche: 3 wide, and the player can sit anywhere on it.
        ConfigurationSection item = convert("""
                item:
                  behaviours:
                    furniture:
                      entity: item_frame
                      solid: true
                      placeable_on:
                        floor: true
                        ceiling: false
                        walls: false
                      hitbox:
                        width: 3
                    furniture_sit:
                      sit_height: 0.6
                      sit_all_solid_blocks: true
                """);
        // CraftEngine measures a seat from the furniture, so each one carries its block's place.
        list(item, "ground", "hitboxes").forEach(hitbox -> {
            List<?> seats = (List<?>) hitbox.get("seats");
            assertEquals(1, seats.size(), "seat on " + hitbox.get("position"));
            String[] position = hitbox.get("position").toString().split(",");
            String[] seat = seats.getFirst().toString().split("[, ]");
            assertEquals(Float.parseFloat(position[0]), Float.parseFloat(seat[0]), 1e-6, "seat " + seats.getFirst());
            assertEquals(Float.parseFloat(position[2]), Float.parseFloat(seat[2]), 1e-6, "seat " + seats.getFirst());
        });
    }

    @Test
    void aDisplayBenchOnAWallReachesToTheRightOfTheWall() throws Exception {
        // fairysky:cec_test_bench_display_wall: width 2, width_offset 0.5 leaves the clicked block empty and fills the
        // two blocks to its right as you face it: on the wall +x, on the floor (where the box turns half) -x.
        ConfigurationSection item = convert("""
                item:
                  behaviours:
                    furniture:
                      entity: item_display
                      solid: true
                      placeable_on:
                        floor: true
                        ceiling: false
                        walls: true
                      hitbox:
                        width: 2
                        width_offset: 0.5
                """);
        assertEquals(List.of("2.0,-0.5,0.5", "1.0,-0.5,0.5"), positions(item, "wall"));
        assertEquals(List.of("-2.0,0.0,0.0", "-1.0,0.0,0.0"), positions(item, "ground"));
    }

    private static final String MAILBOX = """
            item:
              resource:
                material: PAPER
                model_path: furnitures/mailbox
              behaviours:
                furniture:
                  entity: item_frame
                  solid: true
                  hitbox:
                    width: 1
                    height: 2
                  placeable_on:
                    floor: true
                    ceiling: true
                    walls: true
            """;

    @Test
    void aRealItemFrameFacesItsItemAsTheFrameDoes() throws Exception {
        // ItemsAdder keeps real item frames unless auto_convert_to_item_display is on (off by default). The frame
        // turns its item half a turn from the yaw a migrated display takes, so no extra yaw here.
        ConfigurationSection item = convert(MAILBOX);
        Map<String, Object> ground = list(item, "ground", "elements").getFirst();
        assertFalse(ground.containsKey("yaw"), "no half turn on the floor: " + ground);
        assertEquals(List.of(half(), 0.0, 0.0, -half()), floats(ground.get("rotation")), "the item frame preset");
        assertEquals("EIGHT", item.getString("behavior.furniture.placement.ground.rules.rotation"));

        Map<String, Object> wall = list(item, "wall", "elements").getFirst();
        assertFalse(wall.containsKey("pitch"), "a wall frame holds its item upright: " + wall);
        assertFalse(wall.containsKey("rotation"), "and does not turn it: " + wall);

        Map<String, Object> ceiling = list(item, "ceiling", "elements").getFirst();
        assertEquals(List.of(half(), 0.0, 0.0, half()), floats(ceiling.get("rotation")), "a quarter turn forward about X");

        // The hitbox does not move with it.
        assertEquals(List.of("0.0,0.0,0.0", "0.0,1.0,0.0"), positions(item, "ground"));
    }

    @Test
    void oppositeDirectionTurnsARealItemFrameHalfARound() throws Exception {
        ConfigurationSection item = convert(MAILBOX.replace("entity: item_frame", "entity: item_frame\n      opposite_direction: true"));
        assertEquals(180f, list(item, "ground", "elements").getFirst().get("yaw"));
        assertEquals(List.of(0.0, 0.0, 1.0, 0.0), floats(list(item, "wall", "elements").getFirst().get("rotation")));
    }

    @Test
    void aRealItemFrameOnAWallTipsItsBoxOver() throws Exception {
        // fairysky:forgemagie_table: 3 wide, 1 long, 1 high. On a wall ItemsAdder's frame routine runs the length up
        // and down around the frame and the height out from the wall: one row of three blocks level with the frame.
        ConfigurationSection item = convert("""
                item:
                  behaviours:
                    furniture:
                      entity: item_frame
                      solid: true
                      placeable_on:
                        floor: false
                        ceiling: false
                        walls: true
                      hitbox:
                        width: 3
                        length: 1
                        height: 1
                """);
        assertEquals(List.of("-1.0,-0.5,0.5", "0.0,-0.5,0.5", "1.0,-0.5,0.5"), positions(item, "wall"));
    }

    @Test
    void theSeatSitsWhereItemsAddersArmorStandPutsThePlayer() throws Exception {
        // fairysky:chaise_library: sit_height 0.6 puts the player's feet 0.81 lower, above an item frame 1/32 up.
        ConfigurationSection item = convert("""
                item:
                  behaviours:
                    furniture:
                      entity: item_frame
                      placeable_on:
                        floor: true
                        ceiling: false
                        walls: false
                    furniture_sit:
                      sit_height: 0.6
                """);
        Object seat = ((List<?>) list(item, "ground", "hitboxes").getFirst().get("seats")).getFirst();
        String[] parts = seat.toString().split("[, ]");
        assertEquals(0.6 - 0.81 + 1.0 / 32, Double.parseDouble(parts[1]), 1e-4, "seat " + seat);
    }

    private static double half() {
        return Math.round(Math.sqrt(0.5) * 1e4) / 1e4;
    }

    private static List<Double> floats(Object rotation) {
        List<Double> values = new java.util.ArrayList<>();
        if (rotation instanceof float[] array) {
            for (float v : array) {
                values.add(Math.round(v * 1e4) / 1e4 + 0.0);
            }
        } else {
            ((List<?>) rotation).forEach(v -> values.add(Math.round(Double.parseDouble(v.toString()) * 1e4) / 1e4 + 0.0));
        }
        return values;
    }

    @Test
    void gridCellsWalkLikeItemsAdder() {
        assertEquals(List.of(0.0, 1.0), IAItemsConverter.gridCells(-0.5, 1.5, 0.5, 0.5));
        assertEquals(List.of(0.0), IAItemsConverter.gridCells(-0.5, 0.5, 0.5, 0.5));
        assertEquals(List.of(), IAItemsConverter.gridCells(-0.25, 0.25, 0.5, 0.5), "too small to reach a block");
    }
}
