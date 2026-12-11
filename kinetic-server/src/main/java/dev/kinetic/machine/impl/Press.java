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

/** Stamps items lying in the block space below it. */
public class Press extends Machine {
    private static final float STROKE = -0.85f;

    private enum Phase { IDLE, DOWN, UP }

    private Phase phase = Phase.IDLE;
    private int t;
    private int cycle;
    private Item target;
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
                target = findTarget();
                if (target == null) return;
                cycle = (int) Math.max(6, Math.round(640 / Math.abs(speed)));
                phase = Phase.DOWN;
                t = 0;
                manager.hold(target);
                head.translate(0, STROKE, 0, null, cycle / 2);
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

    private BoundingBox workArea() {
        return new BoundingBox(pos.x(), pos.y() - 1, pos.z(), pos.x() + 1, pos.y() - 0.05, pos.z() + 1);
    }

    private Item findTarget() {
        for (Entity e : world().getNearbyEntities(workArea(), e -> e instanceof Item)) {
            Item item = (Item) e;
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
    }

    private void stamp() {
        if (target == null || !target.isValid() || !workArea().overlaps(target.getBoundingBox())) return;
        ItemStack stack = target.getItemStack();
        Processing.PressRecipe r = Processing.press(stack);
        if (r == null || stack.getAmount() < r.inputCount()) return;
        Location at = target.getLocation();
        world().spawnParticle(Particle.ITEM, at.clone().add(0, 0.2, 0), 8, 0.15, 0.05, 0.15, 0.08, stack.asOne());
        world().playSound(at, Sound.BLOCK_ANVIL_LAND, 0.25f, 1.6f);
        if (stack.getAmount() == r.inputCount()) {
            target.setItemStack(r.result().clone());
        } else {
            target.setItemStack(stack.asQuantity(stack.getAmount() - r.inputCount()));
            ItemMoves.drop(at, r.result().clone());
        }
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
        return phase == Phase.IDLE ? "Waiting for items below" : "Pressing";
    }
}
