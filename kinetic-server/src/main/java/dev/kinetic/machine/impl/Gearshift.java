package dev.kinetic.machine.impl;

import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.block.BlockFace;

/** A shaft whose two sides turn opposite ways while powered by redstone. */
public class Gearshift extends RedstoneShaft {
    public Gearshift(MachineManager manager, Pos pos) {
        super(manager, MachineType.GEARSHIFT, pos, "gearshift_body");
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return onAxis(face);
    }

    /** Its speed is the negative side's; when powered the positive side reports the reverse. */
    @Override
    public int faceSign(BlockFace face) {
        return powered ? -1 : Orient.sign(face);
    }

    @Override
    protected float positiveHalfRatio() {
        return powered ? -1 : 1;
    }

    @Override
    public String detail() {
        return powered ? "Reversing (redstone on)" : "Passing through";
    }
}
