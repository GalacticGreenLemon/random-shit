package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.block.BlockFace;

/**
 * A comb of blades that picks ripe crops as it moves past them. It only works
 * as part of something moving: a minecart contraption or a bearing's build.
 */
public class Harvester extends Machine {
    public Harvester(MachineManager manager, Pos pos) {
        super(manager, MachineType.HARVESTER, pos);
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
        parts.add(new DisplayPart("harvester", Orient.facing(facing), false));
    }

    @Override
    public String detail() {
        return "Works when it moves: build it onto a minecart contraption or a bearing's build";
    }
}
