package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.enums.Plugins;
import fr.robie.craftengineconverter.converter.Converter;
import fr.robie.craftengineconverter.converter.itemsadder.IAItemsConverter;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** ItemsAdder item settings run through the real item converter, read back as the CraftEngine YAML it writes. */
class IAItemConversionTest {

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

    static ConfigurationSection convert(String iaYaml, Consumer<IAItemsConverter> step) throws Exception {
        YamlConfiguration ia = new YamlConfiguration();
        ia.loadFromString(iaYaml);
        IAItemsConverter itemConverter = new IAItemsConverter("test:item", converter(), new YamlConfiguration(),
                ia.getConfigurationSection("item"), "test", "item");
        step.accept(itemConverter);

        YamlConfiguration out = new YamlConfiguration();
        ConfigurationSection itemSection = out.createSection("items.test:item");
        itemConverter.getCraftEngineItemsConfiguration().serialize(out, "items.test:item", itemSection);
        return itemSection;
    }

    @Test
    void foodWithoutSaturationStillFeeds() throws Exception {
        ConfigurationSection item = convert("""
                item:
                  food:
                    nutrition: 4
                """, IAItemsConverter::convertFood);
        assertEquals(4, item.getInt("data.components.minecraft:food.nutrition"),
                "ItemsAdder defaults saturation to 0; the food component was dropped");
        assertEquals(0.0, item.getDouble("data.components.minecraft:food.saturation"));
    }
}
