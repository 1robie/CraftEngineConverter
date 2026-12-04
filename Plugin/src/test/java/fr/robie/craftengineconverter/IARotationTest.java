package fr.robie.craftengineconverter;

import fr.robie.craftengineconverter.converter.itemsadder.IAItemsConverter;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class IARotationTest {
    private static final float EPS = 1e-5f;

    @Test
    void readsAxisAngleInDegrees() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("left_rotation.axis_angle.angle", 90);
        yaml.set("left_rotation.axis_angle.axis.y", 2);
        float s = (float) Math.sqrt(0.5);
        assertArrayEquals(new float[]{0f, s, 0f, s}, IAItemsConverter.iaRotation(yaml, "left_rotation"), EPS);
    }

    @Test
    void readsQuaternionsAndAbsentKeys() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("right_rotation.quaternion.x", 1);
        yaml.set("right_rotation.quaternion.w", 0);
        assertArrayEquals(new float[]{1f, 0f, 0f, 0f}, IAItemsConverter.iaRotation(yaml, "right_rotation"), EPS);
        assertNull(IAItemsConverter.iaRotation(yaml, "left_rotation"));
    }

    @Test
    void twoQuarterTurnsMakeAHalfTurn() {
        float s = (float) Math.sqrt(0.5);
        float[] quarterY = {0f, s, 0f, s};
        assertArrayEquals(new float[]{0f, 1f, 0f, 0f}, IAItemsConverter.multiplyQuaternions(quarterY, quarterY), EPS);
        assertArrayEquals(quarterY, IAItemsConverter.multiplyQuaternions(new float[]{0f, 0f, 0f, 1f}, quarterY), EPS);
    }
}
