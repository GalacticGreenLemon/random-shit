package dev.kinetic.machine.impl;

import dev.kinetic.contraption.Contraption;
import dev.kinetic.contraption.GantryMover;
import dev.kinetic.contraption.LinearMove;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.joml.Vector3i;

import java.util.List;
import java.util.UUID;

/**
 * Sits on the side of a gantry shaft, facing away from it. While the shaft
 * turns, it rides along the shaft carrying whatever is built on its front,
 * until the shaft line ends or something is in the way.
 */
public class GantryCarriage extends Machine {
    private static final NamespacedKey OWNER = new NamespacedKey("kinetic", "owner");

    private UUID owner;
    private int retry;
    private int retrySign;
    private String status;

    public GantryCarriage(MachineManager manager, Pos pos) {
        super(manager, MachineType.GANTRY_CARRIAGE, pos);
    }

    public void setOwner(UUID owner) {
        this.owner = owner;
    }

    @Override
    public void onPlacedBy(Player player) {
        owner = player.getUniqueId();
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return false;
    }

    @Override
    public boolean isKinetic() {
        return false;
    }

    /** The gantry shaft it sits on, or null. */
    public GantryShaft shaft() {
        Machine m = manager.at(pos.rel(facing.getOppositeFace()));
        return m instanceof GantryShaft g && g.axis() != Orient.axisOf(facing) ? g : null;
    }

    private int maxBlocks() {
        return Math.max(1, manager.plugin().getConfig().getInt("contraptions.max-blocks", 256));
    }

    @Override
    public void tick(long tick) {
        GantryShaft g = shaft();
        if (g == null) {
            status = "Place it on the side of a gantry shaft";
            return;
        }
        double v = LinearMove.speedOf(g.speed());
        if (v == 0) {
            retry = 0;
            status = null;
            return;
        }
        int sign = v > 0 ? 1 : -1;
        if (sign == retrySign && retry > 0) {
            retry--;
            return;
        }
        retrySign = sign;
        retry = 20;
        BlockFace dir = Orient.positiveFace(g.axis());
        Block anchor = g.block();
        if (!GantryMover.rail(manager, anchor.getRelative(dir, sign), g.axis())) {
            status = "At the end of its gantry shaft";
            return;
        }
        List<Vector3i> footprint = Contraption.footprint(manager, anchor, facing, maxBlocks(), GantryMover.CARRIED,
                Contraption.Rule.STUCK);
        Vector3i d = new Vector3i(dir.getModX() * sign, dir.getModY() * sign, dir.getModZ() * sign);
        if (footprint == null) {
            status = "Too much attached (over " + maxBlocks() + " blocks), or it reaches an unloaded area";
            return;
        }
        if (!LinearMove.canShift(world(), anchor, footprint, d)) {
            status = "Something is in the way";
            return;
        }
        Player who = owner == null ? null : Bukkit.getPlayer(owner);
        if (owner != null && who == null && footprint.size() > 1) {
            status = "Waits for the player who placed it to be online";
            return;
        }
        Contraption.Result r = Contraption.assemble(manager, anchor, facing, maxBlocks(), who, GantryMover.CARRIED,
                Contraption.Rule.STUCK);
        if (r.error() != null) {
            status = r.error();
            return;
        }
        // Taking the build took this carriage out of the world too: it rides along.
        LinearMove move = new LinearMove(manager, r.contraption(), anchor, dir, owner, 0);
        move.spawn();
        manager.addMover(new GantryMover(manager, move, g.axis(), facing));
        world().playSound(center(), Sound.BLOCK_PISTON_EXTEND, 0.4f, 1.3f);
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("gantry_carriage", Orient.facing(facing), false));
    }

    @Override
    public void save(PersistentDataContainer data) {
        if (owner != null) data.set(OWNER, PersistentDataType.STRING, owner.toString());
        else data.remove(OWNER);
    }

    @Override
    public void load(PersistentDataContainer data) {
        try {
            String o = data.get(OWNER, PersistentDataType.STRING);
            owner = o == null ? null : UUID.fromString(o);
        } catch (IllegalArgumentException e) {
            owner = null;
        }
    }

    @Override
    public String detail() {
        if (status != null) return status;
        GantryShaft g = shaft();
        return g == null || g.speed() == 0 ? "Moves when its gantry shaft turns" : null;
    }
}
