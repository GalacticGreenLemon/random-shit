package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.block.BlockFace;

/** Lined up behind a mechanical piston, each gives it one more block of reach. */
public class PistonPole extends Machine {
    public PistonPole(MachineManager manager, Pos pos) {
        super(manager, MachineType.PISTON_POLE, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return false;
    }

    @Override
    public boolean isKinetic() {
        return false;
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("piston_pole", Orient.alongAxis(axis), false));
    }

    @Override
    public String detail() {
        return "Gives the mechanical piston in front of it a block more reach";
    }
}
