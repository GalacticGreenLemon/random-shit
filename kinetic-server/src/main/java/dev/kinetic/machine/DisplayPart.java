package dev.kinetic.machine;

import dev.kinetic.item.KItem;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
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
    private final Vector3f scale = new Vector3f(1f);
    private float spinRatio = 1f;
    private final Vector3f translation = new Vector3f();
    private ItemDisplay entity;
    private float lastAngle;
    /** When set, the part shows this real item (lying in a depot, say) instead of a model. */
    private ItemStack shown;
    private org.bukkit.Color tint;

    public DisplayPart(String model, Quaternionf orient, boolean spins) {
        this.model = model;
        this.orient = orient;
        this.spins = spins;
    }

    /** A part that shows an actual item stack, drawn the way an item frame draws it. */
    public static DisplayPart item(ItemStack stack, Quaternionf orient) {
        DisplayPart p = new DisplayPart(null, orient, false);
        p.shown = stack == null || stack.isEmpty() ? ItemStack.empty() : stack.asOne();
        return p;
    }

    public DisplayPart offset(float x, float y, float z) {
        translation.set(x, y, z);
        return this;
    }

    /** Changes the item shown by a part made with {@link #item}. */
    public void setItem(ItemStack stack) {
        ItemStack next = stack == null || stack.isEmpty() ? ItemStack.empty() : stack.asOne();
        if (next.equals(shown)) return;
        shown = next;
        if (entity != null) entity.setItemStack(shown);
    }

    /** Colour for models drawn with a dye tint (sails). */
    public DisplayPart tint(org.bukkit.Color tint) {
        this.tint = tint;
        return this;
    }

    public void setTint(org.bukkit.Color tint) {
        this.tint = tint;
        if (entity != null && shown == null) entity.setItemStack(KItem.modelStack(model, tint));
    }

    public DisplayPart scale(float scale) {
        this.scale.set(scale);
        return this;
    }

    /** Scales the model along its own axes (stretching a pole or a rope along its length). */
    public DisplayPart scale(float x, float y, float z) {
        this.scale.set(x, y, z);
        return this;
    }

    /** Moves and rescales the part together, animated over {@code ticks} (a pole growing as its head moves). */
    public void reshape(Vector3f translation, Vector3f scale, int ticks) {
        this.translation.set(translation);
        this.scale.set(scale);
        if (entity == null) return;
        push(transformation(lastAngle, null), ticks);
    }

    /** Sets where the part sits and how it's turned, before it's spawned (an arm's joints). */
    public DisplayPart pose(Vector3f translation, Quaternionf rotation) {
        this.translation.set(translation);
        this.orient.set(rotation);
        return this;
    }

    /** Moves and turns the part together, animated over {@code ticks}. */
    public void moveTo(Vector3f translation, Quaternionf rotation, int ticks) {
        pose(translation, rotation);
        if (entity == null) return;
        push(transformation(0, null), ticks);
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
            d.setItemStack(shown != null ? shown : KItem.modelStack(model, tint));
            d.setItemDisplayTransform(shown != null ? ItemDisplay.ItemDisplayTransform.FIXED
                    : ItemDisplay.ItemDisplayTransform.NONE);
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
        if (shown != null || model.equals(this.model)) return;
        this.model = model;
        if (entity != null) entity.setItemStack(KItem.modelStack(model, tint));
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

    /** The transformation this part has at {@code angle} (for drawing it somewhere else, like on a minecart). */
    public Transformation transformationAt(double angle, Vector3f axis) {
        return transformation((float) (angle * spinRatio), spins ? axis : null);
    }

    /** The item stack the part's display shows. */
    public ItemStack displayStack() {
        return shown != null ? shown : KItem.modelStack(model, tint);
    }

    public boolean showsItem() {
        return shown != null;
    }

    private void push(Transformation t, int ticks) {
        animate(entity, t, ticks);
    }

    /**
     * Sends a display a new transformation for the client to animate towards
     * over {@code ticks}. Does nothing if it's already there: resending the
     * timing of a display that hasn't moved makes the client replay its last
     * movement, so a fixed part would bob and a still half would jitter.
     */
    public static void animate(Display d, Transformation t, int ticks) {
        if (t.equals(d.getTransformation())) return;
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(t);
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
