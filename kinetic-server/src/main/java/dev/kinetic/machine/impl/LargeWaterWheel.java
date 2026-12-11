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
 * A wheel three blocks across, standing on its axle block. Water moving
 * through any of the eight blocks around the axle turns it: slower than the
 * small wheel, but with far more stress capacity. The eight blocks it sweeps
 * through have to be clear (air or water).
 */
public class LargeWaterWheel extends Machine {
    private static final double MAX_RPM = 8;

    private double generated;
    private boolean blocked;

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
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                if (i == 0 && j == 0) continue;
                Vector r = a.clone().multiply(i).add(b.clone().multiply(j));
                Block cell = self.getRelative(r.getBlockX(), r.getBlockY(), r.getBlockZ());
                if (cell.getType() == Material.WATER) {
                    torque += r.getCrossProduct(WaterWheel.flow(cell)).dot(axisVec);
                } else if (!cell.isPassable() || manager.at(cell) != null) {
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
        return generated == 0 ? "No moving water around the rim" : null;
    }
}
