package fr.robie.craftengineconverter.api.history;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EntityNbtTest {

    @Test
    void itemFrameRecordedByGetAsStringHasLostItsData() {
        // As recorded on a test server from an ItemsAdder frame: no Item, Facing, block_pos, Fixed or Invisible.
        String recorded = "{Air:300s,Bukkit.updateLevel:2,BukkitValues:{\"itemsadder:placeable_behaviour_type\":\"furniture\","
                + "\"itemsadder:placeable_entity_item\":\"fairysky:wins_1_solo\"},CustomName:{extra:[\"ItemsAdder_furniture\"],text:\"\"},"
                + "Fire:0s,Invulnerable:0b,Motion:[0.0d,0.0d,0.0d],OnGround:0b,PortalCooldown:0,Rotation:[90.0f,0.0f],"
                + "fall_distance:0.0d,id:\"minecraft:item_frame\"}";
        assertTrue(EntityNbt.isHangingWithoutItsData(recorded));
        assertTrue(EntityNbt.isHangingWithoutItsData(recorded.replace("minecraft:item_frame", "minecraft:glow_item_frame")));
        assertTrue(EntityNbt.isHangingWithoutItsData(recorded.replace("minecraft:item_frame", "minecraft:painting")));
    }

    @Test
    void itemFrameWithItsFacingIsRestorable() {
        assertFalse(EntityNbt.isHangingWithoutItsData(
                "{Facing:5b,Fixed:1b,Item:{count:1,id:\"minecraft:paper\"},block_pos:[I;-60,103,51],id:\"minecraft:item_frame\"}"));
        assertFalse(EntityNbt.isHangingWithoutItsData("{facing:2b,id:\"minecraft:painting\",variant:\"minecraft:kebab\"}"));
    }

    @Test
    void otherEntitiesAreNeverRejected() {
        assertFalse(EntityNbt.isHangingWithoutItsData(
                "{billboard:\"fixed\",id:\"minecraft:item_display\",item:{count:1,id:\"minecraft:paper\"}}"));
        assertFalse(EntityNbt.isHangingWithoutItsData("{id:\"minecraft:armor_stand\",Invisible:1b}"));
    }
}
