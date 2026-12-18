package fr.robie.craftengineconverter.common.utils.enums.nexo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Nexo's minimal_type: the lowest tool tier that mines a block. Any tier at or above it mines it too, as in
 * vanilla, where golden tools share the wooden tier.
 */
public enum NexoMinimalType {
    WOODEN(0),
    STONE(1),
    IRON(2),
    GOLDEN(0),
    DIAMOND(3),
    NETHERITE(4),
    WOOD(0);

    private static final String[] TOOLS = {"axe", "pickaxe", "shovel", "hoe", "sword"};

    private final int level;

    NexoMinimalType(int level) {
        this.level = level;
    }

    public List<String> getCorrectTools() {
        List<String> tools = new ArrayList<>();
        for (NexoMinimalType tier : values()) {
            if (tier == WOOD || tier.level < this.level) {
                continue;
            }
            for (String tool : TOOLS) {
                tools.add("minecraft:" + tier.name().toLowerCase(Locale.ROOT) + "_" + tool);
            }
        }
        return tools;
    }
}
