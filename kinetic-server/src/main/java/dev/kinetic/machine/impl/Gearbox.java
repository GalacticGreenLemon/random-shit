package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Pos;
import org.bukkit.block.BlockFace;
import org.joml.Quaternionf;

/**
 * Connects on all six faces. Every face turns the same way when seen from
 * outside the box, so a straight-through pass comes out reversed.
 */
public class Gearbox extends Machine {
    public Gearbox(MachineManager manager, Pos pos) {
        super(manager, MachineType.GEARBOX, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return true;
    }

    @Override
    public int faceSign(BlockFace face) {
        return 1;
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("gearbox", new Quaternionf(), false));
    }
}
