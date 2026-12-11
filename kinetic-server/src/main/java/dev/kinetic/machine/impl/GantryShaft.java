package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.block.BlockFace;

/**
 * A shaft with a rack along it: carries rotation like a shaft, and moves the
 * gantry carriages on its sides along the line while it turns.
 */
public class GantryShaft extends Machine {
    public GantryShaft(MachineManager manager, Pos pos) {
        super(manager, MachineType.GANTRY_SHAFT, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return Orient.axisOf(face) == axis;
    }

    @Override
    public double impactPerRpm() {
        return 0.25;
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("gantry_shaft", Orient.alongAxis(axis), true));
    }
}
