package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Link;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.ItemMoves;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * A belt segment. Rollers turn around the horizontal axis across the belt.
 *
 * <p>Segments placed one at a time ("classic" belts) each take a shaft on
 * their sides, and segments in a line with the same facing drive each other.
 * A belt connected between two shafts is a run of segments sharing a belt id:
 * the shafts became its two pulleys (the only parts that take a shaft), the
 * blocks between are plain belt, and the run is either level or a 45° slope.
 * Breaking any part of it takes the whole belt away and leaves the shafts.
 */
public class Conveyor extends Machine {
    /** Height of the belt surface within the block (belts are half a block tall). */
    public static final double SURFACE = 0.5;
    /** The longest belt that can be connected between two shafts, counting both ends. */
    public static final int MAX_LENGTH = 20;

    /** Not a pulley. */
    public static final int MIDDLE = 0;
    /** The pulley the belt runs from (it continues towards {@link #facing}). */
    public static final int START = 1;
    /** The pulley the belt runs to. */
    public static final int END = 2;

    private static final NamespacedKey KEY_ID = new NamespacedKey("kinetic", "belt_id");
    private static final NamespacedKey KEY_END = new NamespacedKey("kinetic", "belt_end");
    private static final NamespacedKey KEY_SLOPE = new NamespacedKey("kinetic", "belt_slope");

    private long beltId;
    private int end = MIDDLE;
    /** +1: rises towards {@link #facing}; -1: falls; 0: level. */
    private int slope;
    /** Set while the whole belt is being taken apart, so the parts don't each do it again. */
    private boolean dismantling;
    /** How many belts breaking this gives back (the whole belt, for a connected one). */
    private int dropCount = 1;

    private DisplayPart belt;
    /** Whether a sloped part is drawn with a plate covering the block under it. */
    private boolean based;
    /** Whether {@link #belt} is drawn turned round, so its arrows run backwards. */
    private boolean beltFlipped;

    public Conveyor(MachineManager manager, Pos pos) {
        super(manager, MachineType.CONVEYOR, pos);
        setFacing(BlockFace.NORTH);
    }

    @Override
    public void setFacing(BlockFace facing) {
        this.facing = facing;
        this.axis = Orient.horizontalPerpendicular(Orient.axisOf(facing));
    }

    /** Makes this a part of a belt connected between two shafts (before it is placed). */
    public void joinBelt(long id, int end, int slope, BlockFace facing) {
        this.beltId = id;
        this.end = end;
        this.slope = slope;
        setFacing(facing);
    }

    public long beltId() {
        return beltId;
    }

    public int end() {
        return end;
    }

    public int slope() {
        return slope;
    }

    public boolean isPulley() {
        return end != MIDDLE;
    }

    // ---------------------------------------------------------- connections

    @Override
    public boolean hasShaftFace(BlockFace face) {
        if (Orient.axisOf(face) != axis) return false;
        return beltId == 0 || end != MIDDLE;
    }

    /**
     * Whether this segment meets the next one level on its {@code dir} side
     * (a level belt, or the outer side of a sloped belt's pulley).
     */
    private boolean levelSide(BlockFace dir) {
        return slope == 0 || end == START && dir == facing.getOppositeFace() || end == END && dir == facing;
    }

    /** The segment this one runs into on its {@code dir} side ({@link #facing} or its opposite), or null. */
    public Conveyor neighbour(BlockFace dir) {
        if (levelSide(dir)) {
            if (manager.at(pos.rel(dir)) instanceof Conveyor c && c.facing == facing && c.levelSide(dir.getOppositeFace())) {
                return c;
            }
            return null;
        }
        int up = dir == facing ? slope : -slope;
        if (manager.at(pos.rel(dir).add(0, up, 0)) instanceof Conveyor c && beltId != 0 && c.beltId == beltId) return c;
        return null;
    }

    @Override
    public List<Link> extraLinks() {
        List<Link> links = new ArrayList<>(2);
        for (BlockFace f : new BlockFace[]{facing, facing.getOppositeFace()}) {
            Conveyor c = neighbour(f);
            if (c != null) links.add(new Link(c, 1));
        }
        return links;
    }

    @Override
    public double impactPerRpm() {
        return 1;
    }

    /** Turning a connected belt with the wrench would tear it; only classic segments turn. */
    @Override
    public boolean rotate() {
        return beltId == 0 && super.rotate();
    }

    /** The direction things on the belt travel in, or null when stopped. */
    public BlockFace movingTowards() {
        if (speed == 0) return null;
        return speed > 0 ? facing : facing.getOppositeFace();
    }

    /** Where items on this segment are: the space just above its surface (or along its slope). */
    public BoundingBox carryBox() {
        if (slope == 0) {
            return new BoundingBox(pos.x(), pos.y() + SURFACE - 0.05, pos.z(), pos.x() + 1, pos.y() + SURFACE + 0.6, pos.z() + 1);
        }
        return new BoundingBox(pos.x(), pos.y() - 0.1, pos.z(), pos.x() + 1, pos.y() + 1.3, pos.z() + 1);
    }

    private double beltSpeed() {
        return Math.min(0.4, 0.04 + Math.abs(speed) * 0.0025);
    }

    // ----------------------------------------------------------------- ticking

    @Override
    public void tick(long tick) {
        if (slope != 0 && (tick + pos.x() + pos.z()) % 20 == 0 && solidBelow() != based) spawnVisuals();
        if (slope != 0) {
            tickSlope(tick);
            return;
        }
        BlockFace dirFace = movingTowards();
        if (dirFace == null) return;
        Vector dir = Orient.vector(dirFace);
        double v = beltSpeed();
        Location centre = center();
        Block next = block().getRelative(dirFace);
        boolean nextIsBelt = manager.at(next) instanceof Conveyor;
        for (Entity e : world().getNearbyEntities(carryBox(), this::carried)) {
            if (manager.isHeld(e)) continue;
            Vector off = e.getLocation().toVector().subtract(centre.toVector());
            Vector vel = e.getVelocity();
            double along = vel.dot(dir);
            vel.add(dir.clone().multiply(v - along));
            // nudge towards the middle of the belt
            Vector side = off.clone().subtract(dir.clone().multiply(off.dot(dir)));
            side.setY(0);
            vel.subtract(side.multiply(0.15));
            e.setVelocity(vel);

            if (!nextIsBelt && e instanceof Item item && off.dot(dir) > 0.3 && ItemMoves.canReceive(manager, next)) {
                ItemStack left = ItemMoves.insert(manager, next, item.getItemStack());
                if (left == null) item.remove();
                else item.setItemStack(left);
            }
        }
    }

    /** Along the belt towards {@link #facing}, rising or falling with the slope (unit length). */
    private Vector lineDirection() {
        return Orient.vector(facing).setY(slope).normalize();
    }

    /** The middle of the belt surface in this block: the slope runs through it. */
    private Vector surfaceMiddle() {
        return new Vector(pos.x() + 0.5, pos.y() + SURFACE, pos.z() + 0.5);
    }

    // ---------------------------------------------------------- slopes

    /** An item riding a sloped belt: how far along it is from the start pulley, and how it's drawn. */
    private static final class Carried {
        ItemStack stack;
        double t;
        ItemDisplay shown;

        Carried(ItemStack stack, double t) {
            this.stack = stack;
            this.t = t;
        }
    }

    /** Closest two items on a slope may ride (along the belt). */
    private static final double SPACING = 0.55;
    private static final NamespacedKey KEY_ITEMS = new NamespacedKey("kinetic", "belt_items");
    private static final NamespacedKey KEY_ITEM_T = new NamespacedKey("kinetic", "belt_item_t");

    /** Items on a sloped belt, kept by its start pulley (sorted by distance along the belt). */
    private final List<Carried> carried = new ArrayList<>();
    private Conveyor startCache;

    /** The start pulley of this sloped belt, if it's loaded. */
    private Conveyor startPulley() {
        if (end == START) return this;
        if (startCache != null && startCache.isRegistered() && startCache.beltId == beltId) return startCache;
        startCache = null;
        Conveyor c = this;
        for (int i = 0; i < MAX_LENGTH && c != null; i++) {
            if (c.end == START) return startCache = c;
            c = c.neighbour(facing.getOppositeFace());
            if (c != null && c.beltId != beltId) return null;
        }
        return null;
    }

    /** Length of this belt along the slope, from pulley to pulley (start pulley only). */
    private double slopeLength() {
        Conveyor c = this;
        int n = 0;
        while (n < MAX_LENGTH) {
            Conveyor next = c.neighbour(facing);
            if (next == null || next.beltId != beltId) break;
            c = next;
            n++;
            if (c.end == END) break;
        }
        return n * Math.sqrt(2);
    }

    /**
     * Sloped belts carry items themselves, the way Create's belts do: an item
     * dropped on a slope is taken onto the belt, rides up or down it, and
     * comes off at the far pulley onto the belt, chest or machine beyond it,
     * or off the end. (A loose item can't rest on a slope.) Players and mobs
     * are pushed along it instead.
     */
    private void tickSlope(long tick) {
        int sign = speed > 0 ? 1 : speed < 0 ? -1 : 0;
        Conveyor start = startPulley();
        Vector middle = surfaceMiddle();
        for (Entity e : world().getNearbyEntities(carryBox(), this::carried)) {
            if (manager.isHeld(e) || !e.isValid()) continue;
            if (e instanceof Item item) {
                if (start != null && item.getPickupDelay() < 32767) start.takeOn(item);
            } else if (sign != 0) {
                push(e, sign, beltSpeed());
            }
        }
        if (end == START) moveCarried(sign);
    }

    /** Takes a loose item onto this (start pulley's) belt, where it lies along the slope. */
    private void takeOn(Item item) {
        double length = slopeLength();
        double t = item.getLocation().toVector().subtract(surfaceMiddle()).dot(lineDirection());
        t = Math.max(0, Math.min(length, t));
        for (Carried c : carried) if (Math.abs(c.t - t) < SPACING / 2) return; // no room there: leave it
        Carried c = new Carried(item.getItemStack().clone(), t);
        item.remove();
        int i = 0;
        while (i < carried.size() && carried.get(i).t < t) i++;
        carried.add(i, c);
        manager.markChunkDirty(pos);
    }

    private void moveCarried(int sign) {
        if (carried.isEmpty()) return;
        double length = slopeLength();
        double v = beltSpeed();
        boolean changed = false;
        // Front-most first, so each item stops behind the one ahead of it.
        for (int k = 0; k < carried.size(); k++) {
            int i = sign >= 0 ? carried.size() - 1 - k : k;
            Carried c = carried.get(i);
            if (sign != 0) {
                double limit = sign > 0 ? length : 0;
                int aheadIndex = i + sign;
                if (aheadIndex >= 0 && aheadIndex < carried.size()) {
                    double ahead = carried.get(aheadIndex).t;
                    limit = sign > 0 ? Math.min(limit, ahead - SPACING) : Math.max(limit, ahead + SPACING);
                }
                double next = sign > 0 ? Math.min(c.t + v, limit) : Math.max(c.t - v, limit);
                if (next != c.t) changed = true;
                c.t = next;
                if (sign > 0 ? c.t >= length : c.t <= 0) {
                    if (deliver(c, sign, length)) {
                        if (c.shown != null) c.shown.remove();
                        carried.remove(i);
                        if (sign >= 0) {
                            // indexes of the items not yet moved are unchanged going backwards
                        } else {
                            k--;
                        }
                        changed = true;
                        continue;
                    }
                }
            }
            show(c);
        }
        if (changed) manager.markChunkDirty(pos);
    }

    private Location carriedAt(double t) {
        return surfaceMiddle().add(lineDirection().multiply(t)).toLocation(world());
    }

    private void show(Carried c) {
        Location at = carriedAt(c.t).add(0, 0.2, 0);
        if (c.shown == null || !c.shown.isValid()) {
            c.shown = world().spawn(at, ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setItemStack(c.stack.asOne());
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
                d.setTeleportDuration(2);
                d.setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                        new Vector3f(0.75f), new Quaternionf()));
            });
            return;
        }
        Location now = c.shown.getLocation();
        if (now.distanceSquared(at) > 1e-6) c.shown.teleport(at);
    }

    /**
     * An item reaching the far pulley: onto the belt beyond, into the chest
     * or machine beyond, or off the end. Returns false if it has to wait.
     */
    private boolean deliver(Carried c, int sign, double length) {
        Conveyor far = this;
        if (sign > 0) {
            // The end pulley: walk there.
            for (int i = 0; i < MAX_LENGTH; i++) {
                Conveyor n = far.neighbour(facing);
                if (n == null || n.beltId != beltId) break;
                far = n;
                if (far.end == END) break;
            }
        }
        BlockFace out = sign > 0 ? facing : facing.getOppositeFace();
        Block beyond = far.block().getRelative(out);
        Machine m = manager.at(beyond);
        if (m instanceof Conveyor) {
            Item item = world().dropItem(beyond.getLocation().add(0.5, SURFACE + 0.05, 0.5), c.stack);
            item.setVelocity(Orient.vector(out).multiply(beltSpeed()));
            return true;
        }
        if (ItemMoves.canReceive(manager, beyond)) {
            ItemStack left = ItemMoves.insert(manager, beyond, c.stack);
            if (left == null) return true;
            c.stack = left;
            return false;
        }
        if (beyond.isPassable()) {
            Item item = world().dropItem(beyond.getLocation().add(0.5, SURFACE + 0.05, 0.5), c.stack);
            item.setVelocity(Orient.vector(out).multiply(0.1));
            return true;
        }
        return false;
    }

    /** Players and mobs on a slope are pushed along it, and hop up the steps going uphill. */
    private void push(Entity e, int sign, double v) {
        BlockFace dirFace = sign > 0 ? facing : facing.getOppositeFace();
        Vector dir = Orient.vector(dirFace);
        Vector vel = e.getVelocity();
        vel.add(dir.clone().multiply(v - vel.dot(dir)));
        Vector off = e.getLocation().toVector().subtract(center().toVector());
        Vector side = off.clone().subtract(dir.clone().multiply(off.dot(dir)));
        side.setY(0);
        vel.subtract(side.multiply(0.15));
        if (sign * slope > 0 && e.isOnGround()) vel.setY(0.42);
        e.setVelocity(vel);
    }

    /** Drops what a sloped belt was carrying as ordinary items, where each one was. */
    private void dropCarried() {
        for (Carried c : carried) {
            if (c.shown != null) c.shown.remove();
            if (world() != null) world().dropItem(carriedAt(c.t).add(0, 0.1, 0), c.stack);
        }
        carried.clear();
    }

    private void hideCarried() {
        for (Carried c : carried) {
            if (c.shown != null) c.shown.remove();
            c.shown = null;
        }
    }

    @Override
    public void onUnregistered() {
        hideCarried();
    }

    private boolean carried(Entity e) {
        if (e instanceof Display || e instanceof Interaction) return false;
        if (e instanceof Player p) return !p.isFlying() && !p.isSneaking();
        return true;
    }

    // ------------------------------------------------------------- the belt

    /** Every segment of this connected belt that's loaded, this one included. */
    public List<Conveyor> wholeBelt() {
        List<Conveyor> out = new ArrayList<>();
        out.add(this);
        if (beltId == 0) return out;
        for (BlockFace dir : new BlockFace[]{facing, facing.getOppositeFace()}) {
            Conveyor c = this;
            for (int i = 0; i < MAX_LENGTH; i++) {
                Conveyor n = c.neighbour(dir);
                if (n == null || n.beltId != beltId || out.contains(n)) break;
                out.add(n);
                c = n;
            }
        }
        return out;
    }

    /**
     * Breaking any part of a connected belt takes it all away: the blocks
     * between go, and the pulleys turn back into shafts. (Whoever broke it gets
     * the belt item back as this segment's drop.)
     */
    @Override
    public void onRemoved() {
        dropCarried();
        if (beltId == 0 || dismantling) return;
        dismantling = true;
        List<Conveyor> all = wholeBelt();
        dropCount = all.size();
        for (Conveyor c : all) {
            if (c == this) continue;
            c.dismantling = true;
            c.dropCarried();
            manager.remove(c);
            Block b = c.block();
            if (MachineType.Shape.isMachineBlock(b.getType())) b.setType(Material.AIR, true);
            if (c.isPulley()) restoreShaft(c.block(), axis);
            manager.markChunkDirty(c.pos);
        }
        if (isPulley()) {
            // The block is still being broken; put the shaft back once it's gone.
            Block b = block();
            Axis a = axis;
            Bukkit.getScheduler().runTask(manager.plugin(), () -> {
                if (manager.at(b) == null && (b.getType().isAir() || b.isReplaceable())) restoreShaft(b, a);
            });
        }
    }

    @Override
    public ItemStack dropItem() {
        return type.item().stack(dropCount);
    }

    private void restoreShaft(Block b, Axis a) {
        manager.place(MachineType.SHAFT, b, BlockFace.UP, null, null, m -> m.setAxis(a));
    }

    // ------------------------------------------------------------- visuals

    /** The model for {@code base} as the belt moves (arrows run the other way on a part drawn turned round). */
    private String model(String base, boolean flipped) {
        if (speed == 0) return base;
        return (speed > 0) != flipped ? base + "_forward" : base + "_reverse";
    }

    @Override
    protected void onSpeedChanged(double oldSpeed) {
        if (belt == null) return;
        belt.setModel(model(beltModelBase(), beltFlipped));
    }

    private String beltModelBase() {
        if (beltId == 0) return "conveyor";
        if (end == MIDDLE) return "belt_middle";
        return slope == 0 ? "belt_pulley" : "belt_pulley_slope";
    }

    /**
     * Models face north (-Z). A pulley's model has its roller at the back, so
     * the end pulley is drawn turned round; a sloped part is tipped 45°, and
     * a sloped middle stretched to span its block corner to corner.
     */
    @Override
    protected void createParts() {
        beltFlipped = end == END;
        BlockFace drawn = beltFlipped ? facing.getOppositeFace() : facing;
        Quaternionf orient = Orient.yaw(drawn);
        if (slope != 0) {
            int rise = beltFlipped ? -slope : slope;
            orient.rotateX((float) Math.toRadians(45 * rise));
        }
        belt = new DisplayPart(model(beltModelBase(), beltFlipped), orient, false);
        if (slope != 0 && end == MIDDLE) belt.scale(1, 1, (float) Math.sqrt(2));
        parts.add(belt);
        // The invisible slab hides the top of a block under it; a tipped belt can't cover that.
        based = slope != 0 && solidBelow();
        if (based) parts.add(new DisplayPart("belt_base", new Quaternionf(), false));
    }

    private boolean solidBelow() {
        return isRegistered() && block().getRelative(BlockFace.DOWN).getType().isOccluding();
    }

    // ---------------------------------------------------------- persistence

    @Override
    public void save(PersistentDataContainer data) {
        if (beltId == 0) return;
        data.set(KEY_ID, PersistentDataType.LONG, beltId);
        data.set(KEY_END, PersistentDataType.BYTE, (byte) end);
        data.set(KEY_SLOPE, PersistentDataType.BYTE, (byte) slope);
        if (!carried.isEmpty()) {
            ItemStack[] stacks = new ItemStack[carried.size()];
            long[] ts = new long[carried.size()];
            for (int i = 0; i < stacks.length; i++) {
                stacks[i] = carried.get(i).stack;
                ts[i] = Double.doubleToLongBits(carried.get(i).t);
            }
            data.set(KEY_ITEMS, PersistentDataType.BYTE_ARRAY, ItemStack.serializeItemsAsBytes(stacks));
            data.set(KEY_ITEM_T, PersistentDataType.LONG_ARRAY, ts);
        }
    }

    @Override
    public void load(PersistentDataContainer data) {
        beltId = data.getOrDefault(KEY_ID, PersistentDataType.LONG, 0L);
        end = data.getOrDefault(KEY_END, PersistentDataType.BYTE, (byte) 0);
        slope = data.getOrDefault(KEY_SLOPE, PersistentDataType.BYTE, (byte) 0);
        byte[] bytes = data.get(KEY_ITEMS, PersistentDataType.BYTE_ARRAY);
        long[] ts = data.get(KEY_ITEM_T, PersistentDataType.LONG_ARRAY);
        carried.clear();
        if (bytes != null && ts != null) {
            ItemStack[] stacks = ItemStack.deserializeItemsFromBytes(bytes);
            for (int i = 0; i < stacks.length && i < ts.length; i++) {
                if (stacks[i] != null && !stacks[i].isEmpty()) carried.add(new Carried(stacks[i], Double.longBitsToDouble(ts[i])));
            }
        }
    }

    @Override
    public String detail() {
        if (beltId == 0) return null;
        int n = wholeBelt().size();
        String shape = slope == 0 ? "level" : "sloped";
        String text = n + " block " + shape + " belt" + (isPulley() ? ", pulley" : "");
        Conveyor start = slope != 0 ? startPulley() : null;
        if (start != null && !start.carried.isEmpty()) text += ", carrying " + start.carried.size();
        return text;
    }
}
