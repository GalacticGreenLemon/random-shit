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
import org.bukkit.util.Vector;

/**
 * A wheel three blocks across, centred on its axle block. Water moving
 * through the eight blocks around the axle, or past the outside of the rim,
 * turns it: slower than the small wheel, but with far more stress capacity.
 * The eight blocks it sweeps through have to be clear (air or water).
 *
 * Water counts by which way it pushes around the axle, so a current running
 * the same way on both sides cancels out. Lying flat, a stream past one edge
 * turns it; the water it lets into its middle flows both ways and mostly
 * cancels itself.
 */
public class LargeWaterWheel extends Machine {
    private static final double MAX_RPM = 8;

    private double generated;
    private boolean blocked;
    private boolean wet;

    public LargeWaterWheel(MachineManager manager, Pos pos) {
        super(manager, MachineType.LARGE_WATER_WHEEL, pos);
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
        return 64;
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
        BlockFace[] perp = Orient.perpendicular(axis);
        Vector a = Orient.vector(perp[0]);
        Vector b = Orient.vector(perp[1]);
        Vector axisVec = Orient.vector(Orient.positiveFace(axis));
        Block self = block();
        double torque = 0;
        blocked = false;
        wet = false;
        // The 3x3 it sweeps through, and the band just outside its rim.
        for (int i = -2; i <= 2; i++) {
            for (int j = -2; j <= 2; j++) {
                boolean rim = Math.abs(i) <= 1 && Math.abs(j) <= 1;
                if ((i == 0 && j == 0) || (Math.abs(i) == 2 && Math.abs(j) == 2)) continue;
                Vector r = a.clone().multiply(i).add(b.clone().multiply(j));
                Block cell = self.getRelative(r.getBlockX(), r.getBlockY(), r.getBlockZ());
                if (cell.getType() == Material.WATER) {
                    Vector flow = WaterWheel.flow(cell);
                    if (flow.lengthSquared() > 0) wet = true;
                    torque += r.getCrossProduct(flow).dot(axisVec);
                } else if (rim && (!cell.isPassable() || manager.at(cell) != null)) {
                    blocked = true;
                }
            }
        }
        if (blocked || torque == 0) return 0;
        return Math.copySign(Math.min(MAX_RPM, Math.abs(torque) * 2), torque);
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("large_water_wheel", Orient.alongAxis(axis), true));
    }

    @Override
    public String detail() {
        if (blocked) return "Needs a clear 3x3 space around its middle (air or water)";
        if (generated != 0) return null;
        return wet ? "Water pushes both ways round it and cancels out: move it to one side of the flow" : "No moving water around the rim";
    }
}
