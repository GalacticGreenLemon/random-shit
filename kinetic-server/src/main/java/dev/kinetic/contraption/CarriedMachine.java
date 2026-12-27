package dev.kinetic.contraption;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.machine.Network;
import dev.kinetic.machine.impl.Chassis;
import dev.kinetic.machine.impl.Saw;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Axis;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3i;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * A machine riding a minecart as part of its build. It is drawn from its own
 * models, keeps turning (a windmill in the wind, a mechanical bearing geared to
 * the cart's wheels, with whatever was assembled on them), and drills and saws
 * work on what the cart runs into.
 */
public final class CarriedMachine {
    /** Machines a minecart can carry. */
    public static final Set<MachineType> CARRIABLE = Set.of(
            MachineType.WINDMILL, MachineType.MECHANICAL_BEARING, MachineType.DRILL, MachineType.SAW, MachineType.HARVESTER,
            MachineType.CHASSIS);
    private static final ItemStack PICKAXE = new ItemStack(Material.IRON_PICKAXE);
    /** Biggest turn sent as one animation step (the client moves things in straight lines between steps). */
    private static final double MAX_STEP = 12;

    final Vector3i offset;
    final MachineType type;
    final BlockFace facing;
    /** A bearing's assembled build, turning on its front. */
    final Contraption sub;
    boolean reverse;
    double angle;
    /** A chassis's sticky sides and reach. */
    int settings;
    double rpm;
    /** A bearing boring through from a cart: ticks left of the turn it makes before the cart goes on. */
    int sweep;
    /** The speed it bores at while the cart waits. */
    double boreRpm = 16;

    private List<DisplayPart> parts = List.of();
    private final List<ItemDisplay> displays = new ArrayList<>();
    private Vector3f spinAxis = new Vector3f(0, 1, 0);
    private int untilPush;

    // Drill and saw work.
    private Block target;
    private Material targetType;
    private Block refused;
    private int progress;
    private int lastStage = -1;

    CarriedMachine(Vector3i offset, MachineType type, BlockFace facing, Contraption sub, boolean reverse, double angle) {
        this.offset = offset;
        this.type = type;
        this.facing = facing;
        this.sub = sub;
        this.reverse = reverse;
        this.angle = angle;
    }

    public MachineType type() {
        return type;
    }

    /** Drills, saws and harvesters: they work on what they move into. */
    public boolean isTool() {
        return type == MachineType.DRILL || type == MachineType.SAW || type == MachineType.HARVESTER;
    }

    /** Whether it's part way through breaking a block. */
    boolean busy() {
        return target != null && progress > 0;
    }

    /** A copy turned by whole quarter turns around {@code around} (with any build on it). */
    CarriedMachine rotated(Axis around, int quarters) {
        CarriedMachine m = new CarriedMachine(BlockRotation.rotate(offset, around, quarters), type,
                BlockRotation.rotate(facing, around, quarters), sub == null ? null : sub.rotated(around, quarters), reverse, angle);
        m.rpm = rpm;
        m.settings = Chassis.rotate(settings, around, quarters);
        return m;
    }

    // ----------------------------------------------------------------- visuals

    /**
     * Spawns its displays at {@code at}: riding {@code vehicle} (a minecart),
     * or standing still there (a bearing's centre) if it's null.
     */
    void spawn(MachineManager manager, Location at, Entity vehicle, Frame frame) {
        despawn();
        Machine model = type.create(manager, Pos.of(at.getBlock()));
        model.setFacing(facing);
        if (model instanceof Chassis c) c.setSettings(settings);
        parts = model.partsForDrawing();
        spinAxis = model.spinAxisVector();
        for (DisplayPart part : parts) {
            ItemDisplay d = at.getWorld().spawn(at, ItemDisplay.class, e -> {
                e.setItemStack(part.displayStack());
                e.setItemDisplayTransform(part.showsItem() ? ItemDisplay.ItemDisplayTransform.FIXED
                        : ItemDisplay.ItemDisplayTransform.NONE);
                e.setPersistent(false);
                e.setBillboard(Display.Billboard.FIXED);
                e.setShadowRadius(0);
                e.setViewRange(4f);
                e.addScoreboardTag(MachineManager.PART_TAG);
                e.setTransformation(partTransformation(part, frame, angle));
            });
            if (vehicle != null) vehicle.addPassenger(d);
            displays.add(d);
        }
        if (sub != null && vehicle != null) sub.spawnRiding(manager, vehicle, subRotation(frame, angle), subShift(frame));
        untilPush = 0;
    }

    void despawn() {
        for (ItemDisplay d : displays) d.remove();
        displays.clear();
        if (sub != null) sub.despawn();
    }

    boolean visualsValid() {
        if (displays.size() != parts.size()) return false;
        for (ItemDisplay d : displays) if (!d.isValid()) return false;
        return sub == null || sub.visualsValid();
    }

    /** Sends every display where it should be {@code ticks} from now (at the angle it will have turned to by then). */
    void push(Frame frame, double toAngle, int ticks) {
        for (int i = 0; i < displays.size(); i++) {
            ItemDisplay d = displays.get(i);
            if (!d.isValid()) continue;
            DisplayPart.animate(d, partTransformation(parts.get(i), frame, toAngle), ticks);
        }
        if (sub != null) sub.moveTo(subRotation(frame, toAngle), subShift(frame), ticks);
    }

    /** Sends where it will be {@code ticks} from now, at its current speed (the cart turned, say). */
    void pushAhead(Frame frame, int ticks) {
        push(frame, angle + rpm * Network.DEGREES_PER_TICK_PER_RPM * ticks, ticks);
        untilPush = Math.max(1, ticks);
    }

    /** Turns its own parts by one tick at {@code rpm}, without sending anything (something else pushes them). */
    void advance() {
        angle = (angle + rpm * Network.DEGREES_PER_TICK_PER_RPM) % 360000;
    }

    /** Turns by one tick at {@code rpm} and keeps the animation going. */
    void tick(Frame frame) {
        double perTick = rpm * Network.DEGREES_PER_TICK_PER_RPM;
        angle = (angle + perTick) % 360000;
        if (sub != null && !sub.machines().isEmpty()) {
            // Tools on the build: while the bearing stands still they animate themselves;
            // while it turns, its own steps carry them along.
            if (perTick == 0) sub.tickMachines(subRotation(frame, angle), subShift(frame));
            else sub.advanceMachines();
        }
        if (perTick == 0) {
            untilPush = 0;
            return;
        }
        if (--untilPush > 0) return;
        int interval = (int) Math.max(1, Math.min(20, Math.floor(MAX_STEP / Math.abs(perTick))));
        push(frame, angle + perTick * interval, interval);
        untilPush = interval;
    }

    private Vector3f centre(Frame frame) {
        return new Vector3f(offset.x + 0.5f, offset.y + 0.5f, offset.z + 0.5f).sub(frame.pivot());
    }

    private Transformation partTransformation(DisplayPart part, Frame frame, double a) {
        Transformation t = part.transformationAt(a, spinAxis);
        Vector3f at = centre(frame).add(t.getTranslation());
        new Quaternionf(frame.rotation()).transform(at);
        at.add(frame.shift());
        Quaternionf left = new Quaternionf(frame.rotation()).mul(t.getLeftRotation());
        return new Transformation(at, left, t.getScale(), t.getRightRotation());
    }

    private Quaternionf subRotation(Frame frame, double a) {
        return new Quaternionf(frame.rotation()).mul(new Quaternionf().fromAxisAngleDeg(spinAxis, (float) a));
    }

    /** Where this (a bearing) has its centre in the world, for the tools on its build. */
    Location subAnchor(Location cartAt, Frame frame) {
        Vector3f c = centre(frame);
        new Quaternionf(frame.rotation()).transform(c);
        return cartAt.clone().add(c.x, c.y, c.z);
    }

    /** How the build on this bearing is turned, for its tools to find what's in front of them. */
    Frame subFrame(Frame frame) {
        return new Frame(subRotation(frame, angle), new Vector3f(0.5f), subShift(frame));
    }

    /** Where the bearing's centre sits, for its build (which turns around the bearing's centre). */
    private Vector3f subShift(Frame frame) {
        Vector3f c = centre(frame);
        new Quaternionf(frame.rotation()).transform(c);
        return c.add(frame.shift());
    }

    // -------------------------------------------------------------------- work

    /**
     * Drills or saws the block in front of it as the cart moves. Returns true
     * while it's working on a block, which holds the cart there until it's through.
     * {@code at} is the cart's position, {@code owner} who loaded it (asked
     * about protection; nothing is broken without them online), unless the
     * cart was loaded by an assembler an admin placed by command ({@code admin}).
     */
    boolean work(MachineManager manager, Location at, Frame frame, Player owner, boolean admin, long tick,
                 Consumer<ItemStack> sink) {
        Vector3f p = centre(frame).add(facing.getModX(), facing.getModY(), facing.getModZ());
        new Quaternionf(frame.rotation()).transform(p);
        World w = at.getWorld();
        Block b = w.getBlockAt((int) Math.floor(at.getX() + p.x), (int) Math.floor(at.getY() + p.y),
                (int) Math.floor(at.getZ() + p.z));
        if (type == MachineType.HARVESTER) {
            // The space it's moving through and the one it faces (the ground below, say).
            Vector3f c = centre(frame);
            new Quaternionf(frame.rotation()).transform(c);
            Block own = w.getBlockAt((int) Math.floor(at.getX() + c.x), (int) Math.floor(at.getY() + c.y),
                    (int) Math.floor(at.getZ() + c.z));
            if (owner == null && !admin) return false;
            Consumer<ItemStack> out = sink != null ? sink : s -> w.dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), s);
            for (Block x : new Block[]{own, b}) {
                if (manager.at(x) != null) continue;
                if (owner != null && !x.equals(refused) && Harvesting.ripe(x) && manager.checkBreak(x, owner).isCancelled()) {
                    refused = x;
                    continue;
                }
                if (!x.equals(refused)) Harvesting.harvest(x, out);
            }
            return false;
        }
        if (tick % 10 == 0) hurt(b);
        if (owner == null && !admin || !breakable(manager, b)) {
            stop();
            return false;
        }
        if (!b.equals(target) || b.getType() != targetType) {
            stop();
            if (b.equals(refused)) return false;
            if (owner != null && manager.checkBreak(b, owner).isCancelled()) {
                refused = b;
                return false;
            }
            target = b;
            targetType = b.getType();
        }
        float hardness = b.getType().getHardness();
        int needed = (int) Math.max(2, hardness * (type == MachineType.DRILL ? 8 : 5));
        progress++;
        Location mid = b.getLocation().add(0.5, 0.5, 0.5);
        if (progress % 4 == 0) {
            w.playSound(mid, type == MachineType.DRILL ? b.getBlockData().getSoundGroup().getHitSound() : Sound.BLOCK_WOOD_HIT,
                    0.6f, type == MachineType.DRILL ? 0.8f : 1.4f);
        }
        if (progress >= needed) {
            sendStage(b, -1);
            if (type == MachineType.SAW) Saw.cut(b, sink);
            else Harvesting.take(b, PICKAXE, sink);
            target = null;
            targetType = null;
            progress = 0;
            lastStage = -1;
            return true;
        }
        int stage = progress * 10 / needed;
        if (stage != lastStage) sendStage(b, stage);
        lastStage = stage;
        return true;
    }

    private boolean breakable(MachineManager manager, Block b) {
        Material m = b.getType();
        if (m.isAir() || b.isLiquid() || Tag.RAILS.isTagged(m)) return false;
        if (manager.at(b) != null) return false;
        if (type == MachineType.SAW) return Saw.cuttable(m);
        float hardness = m.getHardness();
        return hardness >= 0 && hardness < 30;
    }

    /** Stops working on the current block (the crack goes away). */
    void stop() {
        if (target != null && lastStage >= 0) sendStage(target, -1);
        target = null;
        targetType = null;
        progress = 0;
        lastStage = -1;
    }

    private void hurt(Block b) {
        double damage = type == MachineType.SAW ? 3 : 2;
        for (Entity e : b.getWorld().getNearbyEntities(BoundingBox.of(b), e -> e instanceof LivingEntity)) {
            if (e instanceof Player p && p.getGameMode().isInvulnerable()) continue;
            ((LivingEntity) e).damage(damage);
        }
    }

    private void sendStage(Block b, int stage) {
        float p = stage < 0 ? 0 : Math.min(0.99f, (stage + 1) / 10f);
        int sourceId = -(5000 + (System.identityHashCode(this) & 0xFFFFF));
        for (Player viewer : b.getWorld().getPlayers()) {
            if (viewer.getLocation().distanceSquared(b.getLocation()) < 64 * 64) viewer.sendBlockDamage(b.getLocation(), p, sourceId);
        }
    }

    // ------------------------------------------------------------ persistence

    /** {@code dx,dy,dz;machine:TYPE:FACING:reverse:angle:settings}, then the bearing's build, one {@code >}-prefixed line per block. */
    void serialize(List<String> out) {
        out.add(offset.x + "," + offset.y + "," + offset.z + ";machine:" + type.name() + ":" + facing.name() + ":"
                + reverse + ":" + Math.round(angle * 100) / 100.0 + ":" + settings);
        if (sub != null) for (String line : sub.serialize()) out.add(">" + line);
    }

    /** Drops it (and any build on it) as items, for when there's no room to put it back. */
    void drop(Location at) {
        at.getWorld().dropItemNaturally(at, type.item().stack());
        if (sub != null) sub.dropAll(at);
    }

    /** Where a contraption's displays turn and stand: rotation, the point it turns around, and an offset after. */
    record Frame(Quaternionf rotation, Vector3f pivot, Vector3f shift) {
    }

    static BlockFace facingOf(String name) {
        try {
            BlockFace f = BlockFace.valueOf(name);
            return Orient.SIX.contains(f) ? f : BlockFace.UP;
        } catch (IllegalArgumentException e) {
            return BlockFace.UP;
        }
    }
}
