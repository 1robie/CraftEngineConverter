package fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.element;

import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.ItemElement;
import org.bukkit.DyeColor;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class ArmorStandElement extends ItemElement {
    // One number in CraftEngine: the armor stand's scale attribute, not a per-axis display scale.
    private float scale = 1f;
    private boolean isSmall = false;
    private float yaw = 0f;
    private DyeColor glowColor = DyeColor.WHITE;

    public ArmorStandElement(@NotNull String item) { super(item); }

    public void setScale(float scale) { this.scale = scale; }
    public void setSmall(boolean small) { this.isSmall = small; }
    /** Degrees added to the furniture's own yaw. */
    public void setYaw(float yaw) { this.yaw = yaw; }
    public void setGlowColor(@NotNull DyeColor glowColor) { this.glowColor = glowColor; }

    @Override
    public Map<String, Object> serialize() {
        Map<String, Object> data = new HashMap<>();
        data.put("type", "armor_stand");
        super.serialize(data);
        if (this.scale != 1f)
            data.put("scale", this.scale);
        if (this.isSmall)
            data.put("small", true);
        if (this.yaw != 0f)
            data.put("yaw", this.yaw);
        if (this.glowColor != DyeColor.WHITE)
            data.put("glow-color", this.glowColor.name().toLowerCase(Locale.ROOT));
        return data;
    }
}
