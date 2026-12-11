package dev.kinetic.machine;

import dev.kinetic.item.KItem;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * One visual piece of a machine: an item display entity showing a model from
 * the resource pack. Display entities interpolate their transformation on the
 * client, which is what makes server-driven rotation look smooth.
 */
public final class DisplayPart {
    private String model;
    private final Quaternionf orient;
    private final boolean spins;
    private float scale = 1f;
    private float spinRatio = 1f;
    private final Vector3f translation = new Vector3f();
    private ItemDisplay entity;
    private float lastAngle;

    public DisplayPart(String model, Quaternionf orient, boolean spins) {
        this.model = model;
        this.orient = orient;
        this.spins = spins;
    }

    public DisplayPart scale(float scale) {
        this.scale = scale;
        return this;
    }

    public DisplayPart spinRatio(float ratio) {
        this.spinRatio = ratio;
        return this;
    }

    public boolean spins() {
        return spins;
    }

    public void spawn(Location center) {
        entity = center.getWorld().spawn(center, ItemDisplay.class, d -> {
            d.setItemStack(KItem.modelStack(model));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setPersistent(false);
            d.setBillboard(Display.Billboard.FIXED);
            d.setShadowRadius(0);
            d.setViewRange(1.5f);
            d.addScoreboardTag(MachineManager.PART_TAG);
            d.setTransformation(transformation(0, null));
        });
    }

    public void remove() {
        if (entity != null) entity.remove();
        entity = null;
    }

    public boolean isValid() {
        return entity != null && entity.isValid();
    }

    public void setModel(String model) {
        if (model.equals(this.model)) return;
        this.model = model;
        if (entity != null) entity.setItemStack(KItem.modelStack(model));
    }

    /** Turns the part to {@code angle} degrees around {@code axis}, animated over {@code ticks}. */
    public void rotate(Vector3f axis, double angle, int ticks) {
        if (entity == null) return;
        lastAngle = (float) (angle * spinRatio);
        push(transformation(lastAngle, axis), ticks);
    }

    /** Moves the part, animated over {@code ticks}. */
    public void translate(float x, float y, float z, Vector3f axis, int ticks) {
        translation.set(x, y, z);
        if (entity == null) return;
        push(transformation(lastAngle, axis), ticks);
    }

    private void push(Transformation t, int ticks) {
        entity.setInterpolationDelay(0);
        entity.setInterpolationDuration(ticks);
        entity.setTransformation(t);
    }

    private Transformation transformation(float angleDeg, Vector3f axis) {
        Quaternionf left = new Quaternionf(orient);
        if (axis != null && angleDeg != 0) {
            left = new Quaternionf().fromAxisAngleDeg(axis, angleDeg).mul(orient);
        }
        // The client turns item displays 180 degrees around Y before drawing them; undo that.
        return new Transformation(new Vector3f(translation), left, new Vector3f(scale), new Quaternionf().rotationY((float) Math.PI));
    }
}
