package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.block.BlockFace;

/**
 * A shaft in a casing that changes behaviour while it gets a redstone signal:
 * the clutch disconnects, the gearshift reverses one side.
 */
public abstract class RedstoneShaft extends Machine {
    protected boolean powered;
    private final String body;

    protected RedstoneShaft(MachineManager manager, MachineType type, Pos pos, String body) {
        super(manager, type, pos);
        this.body = body;
    }

    @Override
    public void tick(long tick) {
        if ((tick + pos.hashCode()) % 4 != 0) return;
        boolean now = block().isBlockIndirectlyPowered();
        if (now == powered) return;
        powered = now;
        manager.markAround(pos);
        spawnVisuals();
    }

    /** Spin ratio of the half shaft on the positive side of the axis. */
    protected float positiveHalfRatio() {
        return 1;
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart(body + (powered ? "_on" : ""), Orient.alongAxis(axis), false));
        parts.add(new DisplayPart("shaft_half_neg", Orient.alongAxis(axis), true));
        parts.add(new DisplayPart("shaft_half_pos", Orient.alongAxis(axis), true).spinRatio(positiveHalfRatio()));
    }

    @Override
    public String detail() {
        return powered ? "Redstone: on" : "Redstone: off";
    }

    protected boolean onAxis(BlockFace face) {
        return Orient.axisOf(face) == axis;
    }
}
