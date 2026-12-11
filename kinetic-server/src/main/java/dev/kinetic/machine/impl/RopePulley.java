package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Axis;
import org.bukkit.block.BlockFace;
import org.joml.Quaternionf;

/**
 * Lowers the build hanging below it on a rope and winds it back up: lifts
 * and elevators. Rotation comes in along its horizontal axle; the rope goes
 * down until the build would hit something.
 */
public class RopePulley extends LinearDriver {
    public static final int MAX_ROPE = 192;

    public RopePulley(MachineManager manager, Pos pos) {
        super(manager, MachineType.ROPE_PULLEY, pos, "rope_pulley");
        setAxis(Axis.X);
    }

    @Override
    public BlockFace pushDir() {
        return BlockFace.DOWN;
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return Orient.axisOf(face) == axis;
    }

    @Override
    protected int range() {
        return MAX_ROPE;
    }

    @Override
    protected dev.kinetic.contraption.Contraption.Rule rule() {
        return dev.kinetic.contraption.Contraption.Rule.STUCK;
    }

    @Override
    protected DisplayPart basePart() {
        Quaternionf q = axis == Axis.Z ? new Quaternionf().rotationY((float) Math.PI / 2) : new Quaternionf();
        return new DisplayPart("rope_pulley_base", q, false);
    }

    @Override
    protected String atEnd() {
        return "The rope is all the way out";
    }

    @Override
    protected String describe() {
        return ext == 0 ? "Rope wound in" : "Rope out " + ext + (ext == 1 ? " block" : " blocks");
    }
}
