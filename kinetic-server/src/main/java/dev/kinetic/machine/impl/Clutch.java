package dev.kinetic.machine.impl;

import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Pos;
import org.bukkit.block.BlockFace;

/** A shaft that disconnects while powered by redstone. */
public class Clutch extends RedstoneShaft {
    public Clutch(MachineManager manager, Pos pos) {
        super(manager, MachineType.CLUTCH, pos, "clutch_body");
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return !powered && onAxis(face);
    }

    @Override
    public String detail() {
        return powered ? "Disengaged (redstone on)" : "Engaged";
    }
}
