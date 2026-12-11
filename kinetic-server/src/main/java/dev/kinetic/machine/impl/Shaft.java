package dev.kinetic.machine.impl;

import dev.kinetic.machine.CogKind;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Axis;
import org.bukkit.block.BlockFace;

/** Shafts, cogwheels and large cogwheels: an axle, maybe with teeth. */
public class Shaft extends Machine {
    private final CogKind cog;

    public Shaft(MachineManager manager, Pos pos, CogKind cog) {
        super(manager, switch (cog) {
            case NONE -> MachineType.SHAFT;
            case SMALL -> MachineType.COGWHEEL;
            case LARGE -> MachineType.LARGE_COGWHEEL;
        }, pos);
        this.cog = cog;
    }

    @Override
    public void setAxis(Axis axis) {
        super.setAxis(axis);
        // Neighbouring small cogwheels are offset by half a tooth so they mesh.
        if (cog == CogKind.SMALL) {
            int parity = switch (axis) {
                case X -> pos.y() + pos.z();
                case Y -> pos.x() + pos.z();
                case Z -> pos.x() + pos.y();
            };
            angleOffset = (parity & 1) == 0 ? 0 : 22.5;
        }
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return Orient.axisOf(face) == axis;
    }

    @Override
    public CogKind cogKind() {
        return cog;
    }

    @Override
    protected void createParts() {
        String model = switch (cog) {
            case NONE -> "shaft";
            case SMALL -> "cogwheel";
            case LARGE -> "large_cogwheel";
        };
        parts.add(new DisplayPart(model, Orient.alongAxis(axis), true));
    }
}
