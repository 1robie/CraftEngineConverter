package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.configuration.CraftEngineItemsConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.ItemConfigurationSerializable;
import fr.robie.craftengineconverter.api.configuration.item.components.AttackRangeConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.components.HideTooltipDisplayConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.components.MaxStackSizeConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.components.MinimumAttackChargeConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.components.SwingAnimationConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.components.TooltipDisplayConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.data.HideTooltipConfiguration;
import fr.robie.craftengineconverter.api.enums.ComponentFlag;
import fr.robie.craftengineconverter.api.utils.MinecraftVersion;
import fr.robie.craftengineconverter.api.utils.VersionProfile;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionProfileTest {

    private static VersionProfile at(String version) {
        return VersionProfile.forVersion(MinecraftVersion.parse(version));
    }

    @AfterEach
    void resetTarget() {
        VersionProfile.setTarget(null);
    }

    @ParameterizedTest
    @CsvSource({
            // tooltip_display replaced hide_tooltip / hide_additional_tooltip in 1.21.5.
            "tooltip_display, 1.21.4, false",
            "tooltip_display, 1.21.5, true",
            "minecraft:hide_tooltip, 1.21.4, true",
            "minecraft:hide_tooltip, 1.21.5, false",
            // The 1.21.11 combat components.
            "attack_range, 1.21.10, false",
            "attack_range, 1.21.11, true",
            "minimum_attack_charge, 1.21.11, true",
            "kinetic_weapon, 26.4.1, true",
            // 26.3 removed both.
            "swing_animation, 1.21.10, false",
            "swing_animation, 26.2, true",
            "swing_animation, 26.3, false",
            "map_color, 26.2, true",
            "map_color, 26.3, false",
            // Present across the whole range, or not exposed by Paper at all.
            "max_stack_size, 1.21.4, true",
            "minecraft:custom_data, 26.4.1, true",
            "MINECRAFT:WEAPON, 1.21.5, true",
    })
    void knowsWhichComponentsEachVersionHas(String key, String version, boolean supported) {
        assertEquals(supported, at(version).supportsComponent(key));
    }

    @Test
    void withoutAServerEverythingIsSupported() {
        VersionProfile none = VersionProfile.forVersion(MinecraftVersion.parse(null));
        assertTrue(none.supportsComponent("hide_tooltip"));
        assertTrue(none.supportsComponent("map_color"));
        assertTrue(none.supportsComponent("attack_range"));
        assertEquals("chain", none.vanillaId("chain"));
    }

    @ParameterizedTest
    @CsvSource({
            "chain, 1.21.8, chain",
            "chain, 1.21.9, iron_chain",
            "CHAIN, 26.4.1, iron_chain",
            "minecraft:chain, 1.21.11, minecraft:iron_chain",
            "iron_chain, 1.21.4, chain",
            "minecraft:iron_chain, 1.21.8, minecraft:chain",
            "iron_chain, 1.21.9, iron_chain",
            "stick, 1.21.4, stick",
            "STICK, 26.4.1, STICK",
    })
    void renamesChainEitherWay(String id, String version, String expected) {
        assertEquals(expected, at(version).vanillaId(id));
    }

    /** NEWEST is the version the component tables were extracted for; it must follow paperLatest. */
    @Test
    void tablesCoverTheNewestPaperTheBuildChecks() throws IOException {
        Path catalog = Path.of("..", "gradle", "libs.versions.toml");
        String paperLatest = Files.readAllLines(catalog).stream()
                .map(String::strip)
                .filter(line -> line.startsWith("paperLatest"))
                .map(line -> line.substring(line.indexOf('"') + 1, line.lastIndexOf('"')))
                .findFirst()
                .orElseThrow();
        assertEquals(MinecraftVersion.parse(paperLatest), VersionProfile.NEWEST,
                "paperLatest moved: re-extract the component tables in VersionProfile for " + paperLatest
                        + " and raise NEWEST");
    }

    // --- what serialization writes for a given version ---------------------------------------------------------

    private static ConfigurationSection serializeAt(String version, ItemConfigurationSerializable... parts) {
        VersionProfile.setTarget(at(version));
        CraftEngineItemsConfiguration configuration = new CraftEngineItemsConfiguration("default:test_item", Material.PAPER);
        for (ItemConfigurationSerializable part : parts) configuration.addItemConfiguration(part);
        YamlConfiguration yaml = new YamlConfiguration();
        ConfigurationSection itemSection = yaml.createSection("items.default:test_item");
        configuration.serialize(yaml, "items.default:test_item", itemSection);
        return itemSection;
    }

    @Test
    void leavesOutComponentsTheVersionDoesNotHave() {
        ConfigurationSection item = serializeAt("1.21.10",
                new AttackRangeConfiguration(1, 4, 0, 5, 0.3, 1),
                new MaxStackSizeConfiguration(16));
        assertFalse(item.contains("data.components.minecraft:attack_range"));
        assertEquals(16, item.getInt("data.components.minecraft:max_stack_size"));

        assertTrue(serializeAt("1.21.11", new AttackRangeConfiguration(1, 4, 0, 5, 0.3, 1))
                .isConfigurationSection("data.components.minecraft:attack_range"));
    }

    @Test
    void writesNoEmptyComponentsSectionForADroppedComponent() {
        ConfigurationSection item = serializeAt("26.3", new SwingAnimationConfiguration(6));
        assertFalse(item.contains("data.components"));
    }

    @Test
    void minimumAttackChargeIsABareFloat() {
        ConfigurationSection item = serializeAt("1.21.11", new MinimumAttackChargeConfiguration(0.5f));
        assertEquals(0.5, item.getDouble("data.components.minecraft:minimum_attack_charge"), 1e-6);
        assertFalse(item.contains("data.components.minecraft:attack_charge"));
    }

    @Test
    void hidesTheWholeTooltipTheWayEachVersionDoes() {
        ConfigurationSection old = serializeAt("1.21.4", new HideTooltipDisplayConfiguration(true));
        assertTrue(old.contains("data.components.minecraft:hide_tooltip"));
        assertFalse(old.contains("data.components.minecraft:tooltip_display"));

        ConfigurationSection current = serializeAt("1.21.5", new HideTooltipDisplayConfiguration(true));
        assertTrue(current.getBoolean("data.components.minecraft:tooltip_display.hide_tooltip"));
        assertFalse(current.contains("data.components.minecraft:hide_tooltip"));
    }

    @Test
    void hiddenComponentsFallBackToCraftEngineBefore1_21_5() {
        ConfigurationSection old = serializeAt("1.21.4",
                new HideTooltipConfiguration(List.of(ComponentFlag.LORE)),
                new TooltipDisplayConfiguration(List.of("minecraft:enchantments", "attribute_modifiers")));
        assertFalse(old.contains("data.components.minecraft:tooltip_display"));
        assertEquals(List.of("lore", "enchantments", "attribute_modifiers"), old.getStringList("data.hide-tooltip"));

        ConfigurationSection current = serializeAt("1.21.5",
                new TooltipDisplayConfiguration(List.of("minecraft:enchantments")));
        assertEquals(List.of("minecraft:enchantments"),
                current.getStringList("data.components.minecraft:tooltip_display.hidden_components"));
    }

    @Test
    void neverHidesAComponentTheVersionDoesNotHave() {
        ConfigurationSection item = serializeAt("26.3",
                new HideTooltipConfiguration(List.of(ComponentFlag.MAP_COLOR, ComponentFlag.LORE)),
                new TooltipDisplayConfiguration(List.of("map_color", "lore")));
        assertEquals(List.of("lore"), item.getStringList("data.hide-tooltip"));
        assertEquals(List.of("lore"), item.getStringList("data.components.minecraft:tooltip_display.hidden_components"));
    }
}
