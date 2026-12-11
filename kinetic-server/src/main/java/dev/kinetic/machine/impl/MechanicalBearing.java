package dev.kinetic.machine.impl;

import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Pos;

/** Powered from behind; turns whatever is built on its front at the shaft's speed. */
public class MechanicalBearing extends Bearing {
    public MechanicalBearing(MachineManager manager, Pos pos) {
        super(manager, MachineType.MECHANICAL_BEARING, pos, "mechanical_bearing");
    }

    @Override
    public double impactPerRpm() {
        return contraption == null ? 0.5 : 2 + contraption.size() / 16.0;
    }
}
