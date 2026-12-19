package fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.element;

import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.DisplayProperties;
import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.ItemElement;
import fr.robie.craftengineconverter.api.enums.ItemDisplayType;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class ItemDisplayElement extends ItemElement {
    // CraftEngine's own default: a transform left unwritten renders as NONE, so every other one must be written.
    private ItemDisplayType displayTransform = ItemDisplayType.NONE;
    private float yaw = 0f;
    private float pitch = 0f;

    private final DisplayProperties display = new DisplayProperties();

    public ItemDisplayElement(@NotNull String item) { super(item); }

    public void setDisplayTransform(@NotNull ItemDisplayType transform) { this.displayTransform = transform; }
    /** Degrees added to the furniture's own yaw. */
    public void setYaw(float yaw) { this.yaw = yaw; }
    /** Degrees added to the furniture's own pitch; 90 tips the model forward onto its back. */
    public void setPitch(float pitch) { this.pitch = pitch; }
    public DisplayProperties display() { return this.display; }

    @Override
    public Map<String, Object> serialize() {
        Map<String, Object> data = new HashMap<>();
        data.put("type", "item_display");
        super.serialize(data);
        if (this.displayTransform != ItemDisplayType.NONE)
            data.put("display-transform", this.displayTransform.name().toLowerCase(Locale.ROOT));
        if (this.yaw != 0f)
            data.put("yaw", this.yaw);
        if (this.pitch != 0f)
            data.put("pitch", this.pitch);
        this.display.serialize(data);
        return data;
    }
}
