package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Levelled;
import org.bukkit.util.Vector;

/**
 * Turned by water flowing past its rim. The direction comes from the water:
 * falling water on one side or a current over the top pushes a standing
 * wheel around; a flat wheel (vertical axle) needs a current along one side.
 */
public class WaterWheel extends Machine {
    private double generated;
    /** Whether moving water touched it last time it looked (to explain a wheel that's stuck). */
    private boolean wet;

    public WaterWheel(MachineManager manager, Pos pos) {
        super(manager, MachineType.WATER_WHEEL, pos);
        axis = Axis.X;
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return Orient.axisOf(face) == axis;
    }

    @Override
    public double generatedSpeed() {
        return generated;
    }

    @Override
    public double capacityPerRpm() {
        return 16;
    }

    @Override
    public void tick(long tick) {
        if ((tick + pos.hashCode()) % 20 != 0) return;
        double next = computeSpeed();
        if (next != generated) {
            generated = next;
            manager.markDirty(this);
        }
    }

    private double computeSpeed() {
        Vector axisVec = Orient.vector(Orient.positiveFace(axis));
        double torque = 0;
        wet = false;
        Block self = block();
        for (BlockFace face : Orient.SIX) {
            if (Orient.axisOf(face) == axis) continue;
            Block b = self.getRelative(face);
            if (b.getType() != Material.WATER) continue;
            Vector flow = flow(b);
            if (flow.lengthSquared() == 0) continue;
            wet = true;
            Vector r = Orient.vector(face);
            torque += r.getCrossProduct(flow).dot(axisVec);
        }
        if (torque == 0) return 0;
        return Math.copySign(Math.min(16, Math.abs(torque) * 4), torque);
    }

    /** Rough direction the water in this block is moving. */
    static Vector flow(Block water) {
        if (!(water.getBlockData() instanceof Levelled lv)) return new Vector();
        int level = lv.getLevel();
        if (level >= 8) return new Vector(0, -1, 0);
        Vector v = new Vector();
        Block below = water.getRelative(BlockFace.DOWN);
        if (below.isPassable() && below.getType() != Material.WATER) return new Vector(0, -1, 0);
        for (BlockFace f : Orient.HORIZONTAL) {
            Block n = water.getRelative(f);
            if (n.getType() == Material.WATER && n.getBlockData() instanceof Levelled nl) {
                int nLevel = nl.getLevel() >= 8 ? 0 : nl.getLevel();
                if (nLevel > level) v.add(Orient.vector(f));
                else if (nLevel < level) v.subtract(Orient.vector(f));
            } else if (n.isPassable() && level < 7) {
                v.add(Orient.vector(f));
            }
        }
        return v;
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("water_wheel", Orient.alongAxis(axis), true));
    }

    @Override
    public String detail() {
        if (generated != 0) return null;
        return wet ? "Water pushes both ways round it and cancels out: move it to one side of the flow" : "No moving water around the rim";
    }
}
