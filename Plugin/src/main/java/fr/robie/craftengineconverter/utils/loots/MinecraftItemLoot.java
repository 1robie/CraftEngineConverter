package fr.robie.craftengineconverter.utils.loots;

import fr.robie.craftengineconverter.api.utils.VersionProfile;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

public class MinecraftItemLoot extends ItemLoot {
    private final Material material;

    public MinecraftItemLoot(@NotNull String itemName, int minAmount, int maxAmount, float probability) {
        super(minAmount, maxAmount, probability);
        try {
            // Strip the namespace before upper-casing: replacing "minecraft:" afterwards never matched, so a
            // namespaced id always failed.
            String name = itemName.trim();
            if (name.regionMatches(true, 0, "minecraft:", 0, "minecraft:".length())) {
                name = name.substring("minecraft:".length());
            }
            this.material = Material.valueOf(VersionProfile.target().vanillaId(name.replace("-", "_")).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid Minecraft item name: " + itemName);
        }
    }

    @Override
    public String getItemName() {
        return "minecraft:" + this.material.name().toLowerCase(Locale.ROOT);
    }
}
