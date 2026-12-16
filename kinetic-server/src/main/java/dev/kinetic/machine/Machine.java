package dev.kinetic.machine;

import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Axis;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * A placed machine. In the world it's a barrier block (collision, no texture)
 * plus one or more item display entities that draw it.
 */
public abstract class Machine {
    protected final MachineManager manager;
    protected final MachineType type;
    protected final Pos pos;
    protected Axis axis = Axis.Y;
    protected BlockFace facing = BlockFace.UP;

    // Kinetic state, owned by the solver in MachineManager.
    Network network;
    double ratio = 1;
    protected double speed;
    protected double angleOffset;
    boolean registered;

    protected final List<DisplayPart> parts = new ArrayList<>();
    private long nextVisualTick;
    private boolean moving;

    protected Machine(MachineManager manager, MachineType type, Pos pos) {
        this.manager = manager;
        this.type = type;
        this.pos = pos;
    }

    // ------------------------------------------------------------------ identity

    public MachineType type() {
        return type;
    }

    public Pos pos() {
        return pos;
    }

    public World world() {
        return pos.bukkitWorld();
    }

    public Block block() {
        return pos.block();
    }

    public Location center() {
        return pos.center();
    }

    public Axis axis() {
        return axis;
    }

    public BlockFace facing() {
        return facing;
    }

    public double speed() {
        return speed;
    }

    public Network network() {
        return network;
    }

    public boolean isRegistered() {
        return registered;
    }

    // ------------------------------------------------------------- orientation

    public void setAxis(Axis axis) {
        this.axis = axis;
    }

    public void setFacing(BlockFace facing) {
        this.facing = facing;
        this.axis = Orient.axisOf(facing);
    }

    /** Turns the machine one step (wrench). Returns false if it can't turn. */
    public boolean rotate() {
        switch (type.orient()) {
            case AXIS -> setAxis(Orient.nextAxis(axis));
            case AXIS_HORIZONTAL -> setAxis(Orient.horizontalPerpendicular(axis));
            case FACING, FACING_INTO -> setFacing(Orient.next(Orient.SIX, facing));
            case FACING_HORIZONTAL, PLAYER_HORIZONTAL -> setFacing(Orient.next(Orient.HORIZONTAL, facing));
            default -> {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------ connectivity

    /** Whether a shaft (or anything with an axle) can connect on this face. */
    public abstract boolean hasShaftFace(BlockFace face);

    /**
     * Converts this machine's speed into the rotation seen at a face, measured
     * around the face's outward normal. For anything with an axis that is just
     * the sign of the face along the axis.
     */
    public int faceSign(BlockFace face) {
        return Orient.sign(face);
    }

    /** False for things that never turn (depots, sails): the wrench shows no speed for them. */
    public boolean isKinetic() {
        return true;
    }

    public CogKind cogKind() {
        return CogKind.NONE;
    }

    /** Connections that aren't shafts or cogwheels (conveyor chains). */
    public List<Link> extraLinks() {
        return List.of();
    }

    // ------------------------------------------------------------------ power

    /** RPM this machine produces (signed, around the positive axis), 0 if none. */
    public double generatedSpeed() {
        return 0;
    }

    /** Stress capacity it adds per RPM it generates. */
    public double capacityPerRpm() {
        return 0;
    }

    /** Stress it consumes per RPM it turns at. */
    public double impactPerRpm() {
        return 0;
    }

    void setSpeed(double newSpeed) {
        double old = speed;
        speed = newSpeed;
        if (old != newSpeed) {
            moving = false; // push a fresh animation next tick
            onSpeedChanged(old);
        }
    }

    protected void onSpeedChanged(double oldSpeed) {
    }

    /** The current visual angle of the rotating parts, in degrees. */
    public double angle() {
        return angleOffset + ratio * (network != null ? network.theta : 0);
    }

    // ----------------------------------------------------------------- visuals

    /** Adds this machine's parts to {@link #parts}. */
    protected abstract void createParts();

    public void spawnVisuals() {
        despawnVisuals();
        createParts();
        Location c = center();
        for (DisplayPart p : parts) p.spawn(c);
        applySpin(angle(), 0);
        moving = false;
    }

    public void despawnVisuals() {
        for (DisplayPart p : parts) p.remove();
        parts.clear();
    }

    public boolean visualsValid() {
        for (DisplayPart p : parts) if (!p.isValid()) return false;
        return true;
    }

    /**
     * This machine's parts, made but not spawned, for drawing it somewhere
     * other than its block (a minecart carrying it). Only for unregistered machines.
     */
    public List<DisplayPart> partsForDrawing() {
        parts.clear();
        createParts();
        List<DisplayPart> out = new ArrayList<>(parts);
        parts.clear();
        return out;
    }

    /** Its parts as they look turning at {@code speed} (for a machine that's only drawn, not placed). */
    public List<DisplayPart> partsForDrawing(double speed) {
        this.speed = speed;
        return partsForDrawing();
    }

    public Vector3f spinAxisVector() {
        return spinAxis();
    }

    protected Vector3f spinAxis() {
        return Orient.axisVector(axis);
    }

    protected void applySpin(double angle, int ticks) {
        Vector3f a = spinAxis();
        for (DisplayPart p : parts) if (p.spins()) p.rotate(a, angle, ticks);
    }

    /**
     * Keeps the client-side animation going: sends the angle the parts should
     * reach a few ticks from now and lets the client interpolate towards it.
     * Steps stay under 180 degrees so the interpolation turns the right way.
     */
    void visualTick(long tick) {
        if (speed == 0 || visualsPaused()) {
            moving = false;
            return;
        }
        double perTick = speed * Network.DEGREES_PER_TICK_PER_RPM;
        int interval = (int) Math.max(minVisualInterval(), Math.min(30, Math.floor(maxVisualStep() / Math.abs(perTick))));
        if (!moving || tick >= nextVisualTick) {
            applySpin(angle() + perTick * interval, interval);
            nextVisualTick = tick + interval;
            moving = true;
        }
    }

    /** While true, the parts stay where they are even though the machine has speed (a stalled bearing). */
    protected boolean visualsPaused() {
        return false;
    }

    /**
     * The biggest turn, in degrees, sent as one animation step. The client
     * moves parts in a straight line between steps, which only shows on things
     * far from the axis (a contraption's outer blocks), so those use small steps.
     */
    protected double maxVisualStep() {
        return 90;
    }

    /** Fewest ticks between animation steps, to cap the packets big contraptions send. */
    protected int minVisualInterval() {
        return 1;
    }

    // ---------------------------------------------------------------- gameplay

    public void tick(long tick) {
    }

    /** Right-click with something other than a wrench. Return true if handled. */
    public boolean onUse(Player player, ItemStack hand, boolean sneaking) {
        return false;
    }

    /** Called once when a player places it, with the item they placed. */
    public void onPlaced(ItemStack item) {
    }

    /** Called once with the player who placed it (not for machines placed by commands or contraptions). */
    public void onPlacedBy(Player player) {
    }

    /** The item it drops when broken or picked up. */
    public ItemStack dropItem() {
        return type.item().stack();
    }

    /** Called as the server stops, before machines are saved (a moving build is put back down). */
    public void beforeShutdown() {
    }

    /** Called when the machine is removed from the world (drop contents here). */
    public void onRemoved() {
    }

    /** Called whenever the machine is forgotten: removed, or its chunk unloaded (close menus here). */
    public void onUnregistered() {
    }

    /** A machine appeared or went away on one of its six sides (vaults join up with their neighbours). */
    public void onNeighborChanged() {
    }

    public void save(PersistentDataContainer data) {
    }

    public void load(PersistentDataContainer data) {
    }

    /** Extra line for the wrench readout. */
    public String detail() {
        return null;
    }
}
