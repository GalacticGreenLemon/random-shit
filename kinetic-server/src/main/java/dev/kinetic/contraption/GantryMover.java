package dev.kinetic.contraption;

import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.machine.impl.GantryCarriage;
import dev.kinetic.machine.impl.GantryShaft;
import org.bukkit.Axis;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.EnumSet;
import java.util.Set;

/**
 * A gantry carriage on its way along a gantry shaft, with its build. The
 * carriage is out of the world while it rides (drawn as part of the build)
 * and is put back with the build where it stops.
 */
public final class GantryMover implements MachineManager.Mover {
    /** What a carriage's build takes along: the carriage itself and the machines that work by moving. */
    public static final Set<MachineType> CARRIED;

    static {
        Set<MachineType> s = EnumSet.copyOf(Contraption.ON_BEARINGS);
        s.add(MachineType.GANTRY_CARRIAGE);
        CARRIED = Set.copyOf(s);
    }

    private final MachineManager manager;
    private final LinearMove move;
    private final Axis axis;
    private final BlockFace carriageFacing;

    public GantryMover(MachineManager manager, LinearMove move, Axis axis, BlockFace carriageFacing) {
        this.manager = manager;
        this.move = move;
        this.axis = axis;
        this.carriageFacing = carriageFacing;
    }

    /** Whether {@code b} is a gantry shaft along {@code axis}. */
    public static boolean rail(MachineManager manager, Block b, Axis axis) {
        Machine m = manager.at(b);
        return m instanceof GantryShaft g && g.axis() == axis;
    }

    private Block shaftAt(int whole) {
        return move.anchor().getRelative(move.dir(), whole);
    }

    @Override
    public boolean tick(long tick) {
        Machine m = manager.at(shaftAt((int) Math.rint(move.at())));
        double v = m instanceof GantryShaft g && g.axis() == axis ? LinearMove.speedOf(g.speed()) : 0;
        if (v == 0 || !move.tick(v, whole -> rail(manager, shaftAt(whole), axis), tick)) {
            land();
            return false;
        }
        return true;
    }

    @Override
    public void land() {
        int k = move.land();
        Machine placed = manager.at(shaftAt(k).getRelative(carriageFacing));
        if (placed instanceof GantryCarriage carriage) carriage.setOwner(move.owner());
    }
}
