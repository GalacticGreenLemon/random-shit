package dev.kinetic.machine.impl;

import dev.kinetic.item.Processing;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.ItemMoves;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Axis;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;

import java.util.List;

/**
 * Stamps items directly below it: what a depot holds, items riding a conveyor,
 * or items lying in an empty block underneath.
 */
public class Press extends Machine {
    /** How far the head travels down to reach something lying on a half-height block below. */
    private static final float STROKE_LOW = -0.42f;
    /** ... and to reach the floor of an empty block below. */
    private static final float STROKE_FLOOR = -0.88f;

    private enum Phase { IDLE, DOWN, UP }

    private Phase phase = Phase.IDLE;
    private int t;
    private int cycle;
    private Item target;
    private Depot depot;
    private DisplayPart head;

    public Press(MachineManager manager, Pos pos) {
        super(manager, MachineType.PRESS, pos);
        axis = Axis.X;
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return Orient.axisOf(face) == axis;
    }

    @Override
    public double impactPerRpm() {
        return 8;
    }

    @Override
    public void tick(long tick) {
        if (speed == 0) return; // freezes mid-stroke when stopped
        switch (phase) {
            case IDLE -> {
                if (tick % 4 != 0) return;
                float stroke;
                depot = pressableDepot();
                if (depot != null) {
                    stroke = STROKE_LOW;
                } else {
                    target = findTarget();
                    if (target == null) return;
                    manager.hold(target);
                    stroke = target.getY() > pos.y() - 0.7 ? STROKE_LOW : STROKE_FLOOR;
                }
                cycle = (int) Math.max(6, Math.round(640 / Math.abs(speed)));
                phase = Phase.DOWN;
                t = 0;
                head.translate(0, stroke, 0, null, cycle / 2);
            }
            case DOWN -> {
                hold();
                if (++t >= cycle / 2) {
                    stamp();
                    phase = Phase.UP;
                    head.translate(0, 0, 0, null, cycle - cycle / 2);
                }
            }
            case UP -> {
                hold();
                if (++t >= cycle) {
                    release();
                    phase = Phase.IDLE;
                }
            }
        }
    }

    private Depot pressableDepot() {
        if (!(manager.at(pos.rel(BlockFace.DOWN)) instanceof Depot d)) return null;
        ItemStack held = d.held();
        if (held == null) return null;
        Processing.PressRecipe r = Processing.press(held);
        return r != null && held.getAmount() >= r.inputCount() ? d : null;
    }

    private BoundingBox workArea() {
        return new BoundingBox(pos.x(), pos.y() - 1, pos.z(), pos.x() + 1, pos.y() - 0.05, pos.z() + 1);
    }

    private Item findTarget() {
        for (Entity e : world().getNearbyEntities(workArea(), e -> e instanceof Item)) {
            Item item = (Item) e;
            if (item.getScoreboardTags().contains(madeTag())) continue;
            Processing.PressRecipe r = Processing.press(item.getItemStack());
            if (r != null && item.getItemStack().getAmount() >= r.inputCount()) return item;
        }
        return null;
    }

    private void hold() {
        if (target != null && target.isValid()) {
            target.setVelocity(new Vector(0, Math.min(0, target.getVelocity().getY()), 0));
        }
    }

    private void release() {
        if (target != null) manager.release(target);
        target = null;
        depot = null;
    }

    /** Scoreboard tag on items this press made, so it doesn't press its own output again. */
    private String madeTag() {
        return "kinetic_pressed_" + pos.x() + "_" + pos.y() + "_" + pos.z();
    }

    /** Presses the whole stack in one stroke, like a real press would. */
    private void stamp() {
        if (depot != null) {
            ItemStack held = depot.held();
            Processing.PressRecipe r = held == null ? null : Processing.press(held);
            if (!depot.isRegistered() || r == null || held.getAmount() < r.inputCount()) return;
            int times = held.getAmount() / r.inputCount();
            effects(depot.center().add(0, 0.1, 0), held);
            depot.process(times * r.inputCount(), Processing.split(r.result(), r.result().getAmount() * times));
            return;
        }
        if (target == null || !target.isValid() || !workArea().overlaps(target.getBoundingBox())) return;
        ItemStack stack = target.getItemStack();
        Processing.PressRecipe r = Processing.press(stack);
        if (r == null || stack.getAmount() < r.inputCount()) return;
        int times = stack.getAmount() / r.inputCount();
        int left = stack.getAmount() - times * r.inputCount();
        Location at = target.getLocation();
        effects(at.clone().add(0, 0.2, 0), stack);
        List<ItemStack> made = Processing.split(r.result(), r.result().getAmount() * times);
        target.setItemStack(made.getFirst());
        target.addScoreboardTag(madeTag());
        for (ItemStack extra : made.subList(1, made.size())) ItemMoves.drop(at, extra).addScoreboardTag(madeTag());
        if (left > 0) ItemMoves.drop(at, stack.asQuantity(left));
    }

    private void effects(Location at, ItemStack stack) {
        world().spawnParticle(Particle.ITEM, at, 10, 0.15, 0.05, 0.15, 0.08, stack.asOne());
        world().playSound(at, Sound.BLOCK_ANVIL_LAND, 0.3f, 1.6f);
        world().playSound(at, Sound.BLOCK_PISTON_EXTEND, 0.25f, 0.8f);
    }

    @Override
    public void onRemoved() {
        release();
    }

    @Override
    protected void createParts() {
        Quaternionf orient = axis == Axis.X ? new Quaternionf() : new Quaternionf().rotationY((float) Math.toRadians(90));
        parts.add(new DisplayPart("press_frame", orient, false));
        head = new DisplayPart("press_head", new Quaternionf(), false);
        parts.add(head);
    }

    @Override
    public void spawnVisuals() {
        super.spawnVisuals();
        phase = Phase.IDLE;
        release();
    }

    @Override
    public String detail() {
        return phase == Phase.IDLE ? "Waiting for items below (depot, belt or floor)" : "Pressing";
    }
}
