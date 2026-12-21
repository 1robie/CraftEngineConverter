package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.hitbox.CustomHitbox;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CustomHitboxTest {

    @Test
    void writesTheEntityTypeAsAnIdentifier() {
        CustomHitbox hitbox = new CustomHitbox();
        hitbox.setEntityType(EntityType.SHULKER);
        assertEquals("minecraft:shulker", hitbox.serialize().get("entity-type"));
    }
}
