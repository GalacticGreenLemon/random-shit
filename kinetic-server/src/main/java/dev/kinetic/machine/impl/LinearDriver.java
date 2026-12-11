package dev.kinetic.machine.impl;

import dev.kinetic.contraption.Contraption;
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
import org.joml.Vector3f;
import org.joml.Vector3i;

import java.util.List;
import java.util.UUID;

/**
 * Pushes the build in front of its head out and pulls it back: the mechanical
 * piston (along its facing, as far as its extension poles reach) and the rope
 * pulley (straight down, until something is in the way). Turning one way
 * extends, the other way retracts; the speed sets how fast. When it stops,
 * the blocks are put back as real blocks.
 */
public abstract class LinearDriver extends Machine {
    private static final NamespacedKey EXT = new NamespacedKey("kinetic", "ext");
    private static final NamespacedKey OWNER = new NamespacedKey("kinetic", "owner");
    private static final NamespacedKey BLOCKS = new NamespacedKey("kinetic", "blocks");
    private static final NamespacedKey MOVED = new NamespacedKey("kinetic", "moved");
    private static final NamespacedKey MOVING = new NamespacedKey("kinetic", "moving");

    /** How far the head is out, in whole blocks, while it stands still (and where a move started). */
    protected int ext;
    protected LinearMove move;
    private UUID owner;
    private final String model;
    /** Ticks before it tries again after finding the way blocked, and which way it tried. */
    private int retry;
    private int retrySign;
    private String status;
    private DisplayPart head;
    private DisplayPart pole;

    protected LinearDriver(MachineManager manager, MachineType type, Pos pos, String model) {
        super(manager, type, pos);
        this.model = model;
    }

    /** Which way the head goes out. */
    public abstract BlockFace pushDir();

    /** The furthest the head can go, in blocks. */
    protected abstract int range();

    /** What it takes along: a piston pushes what's lined up in front; a pulley only what's stuck on. */
    protected abstract Contraption.Rule rule();

    /** The still body of the machine. */
    protected abstract DisplayPart basePart();

    /** How far the head is out right now (part way while moving). */
    public double extension() {
        return move == null ? ext : ext + move.at();
    }

    public boolean moving() {
        return move != null;
    }

    private int maxBlocks() {
        return Math.max(1, manager.plugin().getConfig().getInt("contraptions.max-blocks", 256));
    }

    /** The block the head is in (at 0, the machine's own block): the build's offsets count from it. */
    private Block headBlock() {
        return block().getRelative(pushDir(), ext);
    }

    /** Whether the head may stand {@code whole} blocks from where this move started. */
    private boolean allows(int whole) {
        int e = ext + whole;
        if (e < 0 || e > range()) return false;
        if (e == 0) return true;
        Block b = block().getRelative(pushDir(), e);
        return Contraption.free(world(), b.getX(), b.getY(), b.getZ());
    }

    @Override
    public boolean rotate() {
        return move == null && ext == 0 && super.rotate();
    }

    @Override
    public double impactPerRpm() {
        if (move == null) return 0.5;
        return 2 + (move.build() == null ? 0 : move.build().size() / 16.0);
    }

    @Override
    public void onPlacedBy(Player player) {
        owner = player.getUniqueId();
    }

    // -------------------------------------------------------------------- tick

    @Override
    public void tick(long tick) {
        double v = LinearMove.speedOf(speed);
        if (move != null) {
            if (v == 0 || !move.tick(v, this::allows, tick)) land();
            return;
        }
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
        start(sign);
    }

    /** Lifts the build in front of the head and starts moving it, if it can go one block {@code sign}-wards. */
    private void start(int sign) {
        int e = ext + sign;
        if (e < 0 || e > range()) {
            status = sign > 0 ? atEnd() : null;
            return;
        }
        Block headBlock = headBlock();
        BlockFace dir = pushDir();
        List<Vector3i> footprint = Contraption.footprint(manager, headBlock, dir, maxBlocks(), Contraption.ON_BEARINGS, rule());
        if (footprint == null) {
            status = "Too much attached (over " + maxBlocks() + " blocks), or it reaches an unloaded area";
            return;
        }
        // Going out, the head moves into the build's back (which moves away); the
        // way back in, and the way out with nothing attached, must be clear.
        if ((footprint.isEmpty() || sign < 0) && !allows(sign)) {
            status = "Something is in the way";
            return;
        }
        Contraption build = null;
        if (!footprint.isEmpty()) {
            Vector3i d = new Vector3i(dir.getModX() * sign, dir.getModY() * sign, dir.getModZ() * sign);
            if (!LinearMove.canShift(world(), headBlock, footprint, d)) {
                status = "Something is in the way";
                return;
            }
            Player who = owner == null ? null : Bukkit.getPlayer(owner);
            if (owner != null && who == null) {
                status = "Waits for the player who placed it to be online";
                return;
            }
            Contraption.Result r = Contraption.assemble(manager, headBlock, dir, maxBlocks(), who, Contraption.ON_BEARINGS, rule());
            if (r.error() != null) {
                status = r.error();
                return;
            }
            build = r.contraption();
        }
        status = null;
        retry = 0;
        begin(new LinearMove(manager, build, headBlock, dir, owner, 0));
        world().playSound(center(), Sound.BLOCK_PISTON_EXTEND, 0.5f, sign > 0 ? 0.8f : 0.7f);
    }

    private void begin(LinearMove m) {
        move = m;
        move.setFollower((at, ticks) -> moveHead(ext + at, ticks));
        move.spawn();
        manager.markDirty(this);
        manager.markChunkDirty(pos);
    }

    /** Puts the build back down where it is. */
    public void land() {
        if (move == null) return;
        LinearMove m = move;
        move = null;
        int k = m.land();
        ext = Math.max(0, ext + k);
        moveHead(ext, 1);
        manager.markDirty(this);
        manager.markChunkDirty(pos);
        world().playSound(center(), Sound.BLOCK_PISTON_CONTRACT, 0.4f, 1.1f);
    }

    protected String atEnd() {
        return "Fully extended: add extension poles behind it to reach further";
    }

    @Override
    public void beforeShutdown() {
        land();
    }

    @Override
    public void onRemoved() {
        land();
    }

    // ----------------------------------------------------------------- visuals

    private Vector3f along(double d) {
        BlockFace f = pushDir();
        return new Vector3f((float) (f.getModX() * d), (float) (f.getModY() * d), (float) (f.getModZ() * d));
    }

    /** Sets a head and pole drawn elsewhere (a ponder scene) to {@code x} blocks out. */
    public void shape(DisplayPart head, DisplayPart pole, double x) {
        Vector3f h = along(x);
        head.offset(h.x, h.y, h.z);
        pole.reshape(along(0.25 + x / 2), new Vector3f(1, (float) Math.max(x, 0.001), 1), 0);
    }

    /** The head plate sits at the far end of its block; the pole (or rope) fills the gap back to the body. */
    private void moveHead(double x, int ticks) {
        if (head == null) return;
        Vector3f h = along(x);
        head.translate(h.x, h.y, h.z, null, ticks);
        pole.reshape(along(0.25 + x / 2), new Vector3f(1, (float) Math.max(x, 0.001), 1), ticks);
    }

    @Override
    protected void createParts() {
        double x = extension();
        parts.add(basePart());
        Vector3f h = along(x);
        head = new DisplayPart(model + "_head", Orient.facing(pushDir()), false).offset(h.x, h.y, h.z);
        Vector3f p = along(0.25 + x / 2);
        pole = new DisplayPart(model + "_pole", Orient.facing(pushDir()), false).offset(p.x, p.y, p.z)
                .scale(1, (float) Math.max(x, 0.001), 1);
        parts.add(head);
        parts.add(pole);
    }

    @Override
    public void spawnVisuals() {
        super.spawnVisuals();
        if (move != null) {
            move.setFollower((at, ticks) -> moveHead(ext + at, ticks));
            move.spawn();
        }
    }

    @Override
    public void despawnVisuals() {
        super.despawnVisuals();
        if (move != null) move.despawn();
    }

    @Override
    public boolean visualsValid() {
        return super.visualsValid() && (move == null || move.visualsValid());
    }

    // ------------------------------------------------------------- persistence

    @Override
    public void save(PersistentDataContainer data) {
        data.set(EXT, PersistentDataType.INTEGER, ext);
        if (owner != null) data.set(OWNER, PersistentDataType.STRING, owner.toString());
        else data.remove(OWNER);
        if (move != null) {
            data.set(MOVING, PersistentDataType.BOOLEAN, true);
            data.set(MOVED, PersistentDataType.DOUBLE, move.at());
            if (move.build() != null) data.set(BLOCKS, PersistentDataType.LIST.strings(), move.build().serialize());
            else data.remove(BLOCKS);
        } else {
            data.remove(MOVING);
            data.remove(MOVED);
            data.remove(BLOCKS);
        }
    }

    @Override
    public void load(PersistentDataContainer data) {
        ext = data.getOrDefault(EXT, PersistentDataType.INTEGER, 0);
        try {
            String o = data.get(OWNER, PersistentDataType.STRING);
            owner = o == null ? null : UUID.fromString(o);
        } catch (IllegalArgumentException e) {
            owner = null;
        }
        if (data.getOrDefault(MOVING, PersistentDataType.BOOLEAN, false)) {
            // Cut off part way (a crash): carry on from where it was; it lands as soon as it stops.
            List<String> lines = data.get(BLOCKS, PersistentDataType.LIST.strings());
            Contraption build = lines == null || lines.isEmpty() ? null : Contraption.deserialize(Orient.axisOf(pushDir()), lines);
            move = new LinearMove(manager, build, headBlock(), pushDir(), owner,
                    data.getOrDefault(MOVED, PersistentDataType.DOUBLE, 0.0));
        }
    }

    @Override
    public String detail() {
        if (move != null) {
            int n = move.build() == null ? 0 : move.build().size();
            return (move.held() ? "Waiting for its drills: " : "Moving: ") + (n == 0 ? "nothing attached" : n + " blocks attached");
        }
        String where = describe();
        return status == null ? where : where + ". " + status;
    }

    /** How far out it is, for the wrench. */
    protected String describe() {
        return "Extended " + ext + " of " + range() + " blocks";
    }
}
