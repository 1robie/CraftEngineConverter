package fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.hitbox;

import fr.robie.craftengineconverter.api.utils.FloatsUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public abstract class BaseHitbox implements Hitbox {
    protected final FloatsUtils position = new FloatsUtils(3, new float[]{0, 0, 0});
    /** Each seat as x, y, z and yaw, measured like the position from the furniture's origin. */
    protected final List<float[]> seats = new ArrayList<>();

    public void setPosition(float x, float y, float z) {
        this.position.setValue(0, x);
        this.position.setValue(1, y);
        this.position.setValue(2, z);
    }
    public void addSeat(float x, float y, float z, float yaw) { this.seats.add(new float[]{x, y, z, yaw}); }

    protected void serialize(Map<String, Object> data) {
        data.put("position", this.position.toString());
        if (!this.seats.isEmpty())
            data.put("seats", this.seats.stream().map(seat -> seat[0] + "," + seat[1] + "," + seat[2] + " " + seat[3]).toList());
    }

    /** Turns the hitbox half a turn about the furniture's vertical axis. */
    public void turnHalf() {
        // 0f - v, not -v: a negated zero would be written as -0.0.
        this.position.setValue(0, 0f - this.position.getValue(0));
        this.position.setValue(2, 0f - this.position.getValue(2));
        // CraftEngine measures a seat from the furniture's origin too, so it turns with the hitbox.
        for (float[] seat : this.seats) {
            seat[0] = 0f - seat[0];
            seat[2] = 0f - seat[2];
        }
    }

    public void addPosition(float x, float y, float z) {
        this.position.addValue(0, x);
        this.position.addValue(1, y);
        this.position.addValue(2, z);
    }
}
