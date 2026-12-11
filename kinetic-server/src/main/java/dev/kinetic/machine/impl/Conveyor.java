package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Link;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.ItemMoves;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

/**
 * A belt segment. Rollers turn around the horizontal axis across the belt;
 * segments in a line with the same facing drive each other.
 */
public class Conveyor extends Machine {
    /** Height of the belt surface within the block (belts are half a block tall). */
    public static final double SURFACE = 0.5;

    private DisplayPart belt;

    public Conveyor(MachineManager manager, Pos pos) {
        super(manager, MachineType.CONVEYOR, pos);
        setFacing(BlockFace.NORTH);
    }

    @Override
    public void setFacing(BlockFace facing) {
        this.facing = facing;
        this.axis = Orient.horizontalPerpendicular(Orient.axisOf(facing));
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return Orient.axisOf(face) == axis;
    }

    @Override
    public List<Link> extraLinks() {
        List<Link> links = new ArrayList<>(2);
        for (BlockFace f : new BlockFace[]{facing, facing.getOppositeFace()}) {
            if (manager.at(pos.rel(f)) instanceof Conveyor c && c.facing == facing) links.add(new Link(c, 1));
        }
        return links;
    }

    @Override
    public double impactPerRpm() {
        return 1;
    }

    /** The direction things on the belt travel in, or null when stopped. */
    public BlockFace movingTowards() {
        if (speed == 0) return null;
        return speed > 0 ? facing : facing.getOppositeFace();
    }

    @Override
    protected void onSpeedChanged(double oldSpeed) {
        if (belt == null) return;
        belt.setModel(speed == 0 ? "conveyor" : speed > 0 ? "conveyor_forward" : "conveyor_reverse");
    }

    @Override
    public void tick(long tick) {
        BlockFace dirFace = movingTowards();
        if (dirFace == null) return;
        Vector dir = Orient.vector(dirFace);
        double v = Math.min(0.4, 0.04 + Math.abs(speed) * 0.0025);
        BoundingBox box = new BoundingBox(pos.x(), pos.y() + SURFACE - 0.05, pos.z(), pos.x() + 1, pos.y() + SURFACE + 0.6, pos.z() + 1);
        Location centre = center();
        Block next = block().getRelative(dirFace);
        boolean nextIsBelt = manager.at(next) instanceof Conveyor;
        for (Entity e : world().getNearbyEntities(box, this::carried)) {
            if (manager.isHeld(e)) continue;
            Vector off = e.getLocation().toVector().subtract(centre.toVector());
            Vector vel = e.getVelocity();
            double along = vel.dot(dir);
            vel.add(dir.clone().multiply(v - along));
            // nudge towards the middle of the belt
            Vector side = off.clone().subtract(dir.clone().multiply(off.dot(dir)));
            side.setY(0);
            vel.subtract(side.multiply(0.15));
            e.setVelocity(vel);

            if (!nextIsBelt && e instanceof Item item && off.dot(dir) > 0.3 && ItemMoves.canReceive(manager, next)) {
                ItemStack left = ItemMoves.insert(manager, next, item.getItemStack());
                if (left == null) item.remove();
                else item.setItemStack(left);
            }
        }
    }

    private boolean carried(Entity e) {
        if (e instanceof Display || e instanceof Interaction) return false;
        if (e instanceof Player p) return !p.isFlying() && !p.isSneaking();
        return true;
    }

    @Override
    protected void createParts() {
        String model = speed == 0 ? "conveyor" : speed > 0 ? "conveyor_forward" : "conveyor_reverse";
        belt = new DisplayPart(model, Orient.yaw(facing), false);
        parts.add(belt);
    }
}
