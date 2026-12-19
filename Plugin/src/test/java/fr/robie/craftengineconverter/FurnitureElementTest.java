package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.element.ArmorStandElement;
import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.element.ItemDisplayElement;
import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.hitbox.InteractionHitbox;
import fr.robie.craftengineconverter.api.enums.ItemDisplayType;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** What furniture elements write, checked against CraftEngine's defaults for an unwritten key. */
class FurnitureElementTest {

    @Test
    void writesFixedBecauseCraftEngineDefaultsToNone() {
        ItemDisplayElement element = new ItemDisplayElement("default:chair");
        element.setDisplayTransform(ItemDisplayType.FIXED);
        assertEquals("fixed", element.serialize().get("display-transform"),
                "left out, CraftEngine renders NONE and ignores the model's display.fixed scale and rotation");
    }

    @Test
    void leavesOutNoneAndAZeroYaw() {
        Map<String, Object> data = new ItemDisplayElement("default:chair").serialize();
        assertFalse(data.containsKey("display-transform"));
        assertFalse(data.containsKey("yaw"));
    }

    @Test
    void writesYawOnDisplaysAndArmorStands() {
        ItemDisplayElement display = new ItemDisplayElement("default:chair");
        display.setYaw(180f);
        assertEquals(180f, display.serialize().get("yaw"));

        ArmorStandElement armorStand = new ArmorStandElement("default:chair");
        armorStand.setYaw(180f);
        assertEquals(180f, armorStand.serialize().get("yaw"));
    }

    @Test
    void writesPitchForWallFurniture() {
        ItemDisplayElement display = new ItemDisplayElement("default:shelf");
        display.setPitch(90f);
        assertEquals(90f, display.serialize().get("pitch"));
        assertFalse(new ItemDisplayElement("default:shelf").serialize().containsKey("pitch"));
    }

    @Test
    void writesAnArmorStandScaleAsOneNumber() {
        ArmorStandElement armorStand = new ArmorStandElement("default:chair");
        armorStand.setScale(0.5f);
        assertEquals(0.5f, armorStand.serialize().get("scale"), "CraftEngine reads a float, not x,y,z");
    }

    @Test
    void halfATurnMirrorsXAndZButNotY() {
        InteractionHitbox hitbox = new InteractionHitbox();
        hitbox.setPosition(0.5f, 1f, 0f);
        hitbox.turnHalf();
        assertEquals("-0.5,1.0,0.0", hitbox.serialize().get("position"), "no negative zero either");
    }
}
