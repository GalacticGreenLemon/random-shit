package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.block.BlockFace;

/**
 * Pushes the build on its front out along its facing and pulls it back.
 * Rotation comes in from any side; extension poles lined up behind it set how
 * far it reaches, a block each.
 */
public class MechanicalPiston extends LinearDriver {
    public static final int MAX_POLES = 32;

    public MechanicalPiston(MachineManager manager, Pos pos) {
        super(manager, MachineType.MECHANICAL_PISTON, pos, "mechanical_piston");
    }

    @Override
    public BlockFace pushDir() {
        return facing;
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return Orient.axisOf(face) != axis;
    }

    @Override
    protected int range() {
        BlockFace back = facing.getOppositeFace();
        int n = 0;
        while (n < MAX_POLES) {
            Machine m = manager.at(pos.rel(back, n + 1));
            if (!(m instanceof PistonPole pole) || pole.axis() != axis) break;
            n++;
        }
        return n;
    }

    @Override
    protected dev.kinetic.contraption.Contraption.Rule rule() {
        return dev.kinetic.contraption.Contraption.Rule.PUSH;
    }

    @Override
    protected DisplayPart basePart() {
        return new DisplayPart("mechanical_piston_base", Orient.facing(facing), false);
    }
}
