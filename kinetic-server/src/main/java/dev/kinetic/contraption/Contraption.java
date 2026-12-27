package dev.kinetic.contraption;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.item.KItem;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.impl.Bearing;
import dev.kinetic.machine.impl.Chassis;
import dev.kinetic.machine.impl.Sail;
import dev.kinetic.machine.impl.Windmill;
import dev.kinetic.util.Orient;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.DyedItemColor;
import org.bukkit.Color;
import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Barrel;
import org.bukkit.block.Chest;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3i;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Real blocks lifted out of the world and turned around a bearing. Each block
 * is drawn by a block display entity placed at the bearing's centre; turning
 * the contraption means sending every display a new transformation, which the
 * client animates. When it stops, the blocks go back into the world at the
 * nearest quarter turn.
 */
public final class Contraption {
    /**
     * One block, as an offset from the bearing. A sail has {@code sail} set to
     * the way it faces (and no block data: it is drawn from its model).
     */
    public record Piece(Vector3i offset, BlockData data, BlockFace sail, Color color, ItemStack[] contents) {
        Piece(Vector3i offset, BlockData data) {
            this(offset, data, null, null, null);
        }

        Piece(Vector3i offset, BlockFace sail, Color color) {
            this(offset, null, sail, color, null);
        }

        /** A chest or barrel, with what's in it (a live array: drills fill it as it rides). */
        Piece(Vector3i offset, BlockData data, ItemStack[] contents) {
            this(offset, data, null, null, contents);
        }

        boolean isSail() {
            return sail != null;
        }
    }

    /** Assembly either gives a contraption or says why it couldn't. */
    public record Result(Contraption contraption, String error) {
        static Result fail(String error) {
            return new Result(null, error);
        }
    }

    private final Axis axis;
    private final List<Piece> pieces;
    /** Machines riding along (only on minecarts). */
    private final List<CarriedMachine> machines;
    private final List<Display> displays = new ArrayList<>();
    /** Super glue riding along, as offsets from the anchor: put back where the build lands. */
    private final List<Glue.Box> glue = new ArrayList<>();
    /** The point offsets turn around, in block units from the anchor block's corner. */
    private final Vector3f pivot = new Vector3f(0.5f);
    /** Added after turning: where the displays sit relative to the pivot. */
    private final Vector3f shift = new Vector3f();

    private Contraption(Axis axis, List<Piece> pieces) {
        this(axis, pieces, new ArrayList<>());
    }

    private Contraption(Axis axis, List<Piece> pieces, List<CarriedMachine> machines) {
        this.axis = axis;
        this.pieces = pieces;
        this.machines = machines;
    }

    public List<CarriedMachine> machines() {
        return Collections.unmodifiableList(machines);
    }

    public Axis axis() {
        return axis;
    }

    public List<Piece> pieces() {
        return Collections.unmodifiableList(pieces);
    }

    public int size() {
        int n = pieces.size();
        for (CarriedMachine m : machines) n += 1 + (m.sub == null ? 0 : m.sub.size());
        return n;
    }

    /**
     * Where it turns around and where its displays stand. A bearing's
     * contraption turns around the bearing's centre, with the displays there;
     * one on a minecart turns around the cart, with the displays riding it.
     */
    public void setPivot(Vector3f pivot, Vector3f shift) {
        this.pivot.set(pivot);
        this.shift.set(shift);
    }

    public List<Display> displays() {
        return Collections.unmodifiableList(displays);
    }

    /** Sails, plus wool blocks (which work as sails too). */
    public int sailCount() {
        int n = 0;
        for (Piece p : pieces) if (p.isSail() || Tag.WOOL.isTagged(p.data().getMaterial())) n++;
        return n;
    }

    // ---------------------------------------------------------------- assembly

    /** Machines a bearing's build can take along: the ones that work by moving, and the frames holding it. */
    public static final Set<MachineType> ON_BEARINGS = Set.of(MachineType.DRILL, MachineType.SAW, MachineType.HARVESTER,
            MachineType.CHASSIS);

    /** Whether a block can be part of a contraption (with the given machines allowed along). */
    private static boolean movable(MachineManager manager, Block b, Set<MachineType> machinesAllowed) {
        Material m = b.getType();
        if (m.isAir() || b.isLiquid() || b.isReplaceable()) return false;
        if (MachineType.Shape.isMachineBlock(m)) {
            Machine machine = manager.at(b);
            return machine instanceof Sail || machine != null && machinesAllowed.contains(machine.type());
        }
        if (m.getHardness() < 0) return false; // bedrock, barriers, portals, command blocks
        if (storage(b) != null) return true;
        // Signs, banners, furnaces...: their text and contents would be lost.
        return !(b.getState(false) instanceof TileState);
    }

    /** The inventory a chest or barrel keeps (each half of a double chest its own), or null. */
    private static org.bukkit.inventory.Inventory storage(Block b) {
        var state = b.getState(false);
        if (state instanceof Chest chest) return chest.getBlockInventory();
        if (state instanceof Barrel barrel) return barrel.getInventory();
        return null;
    }

    /**
     * Collects every block connected to the one in front of the bearing (not
     * going behind the bearing), checks each with protection plugins, then
     * takes them out of the world.
     */
    public static Result assemble(MachineManager manager, Block bearing, BlockFace facing, int maxBlocks, Player player) {
        return assemble(manager, bearing, facing, maxBlocks, player, ON_BEARINGS);
    }

    /**
     * Like {@link #assemble(MachineManager, Block, BlockFace, int, Player)},
     * taking along the machines in {@code machinesAllowed} (a minecart takes
     * bearings with their builds, too).
     */
    public static Result assemble(MachineManager manager, Block bearing, BlockFace facing, int maxBlocks, Player player,
                                  Set<MachineType> machinesAllowed) {
        return assemble(manager, bearing, facing, maxBlocks, player, machinesAllowed, Rule.WHOLE);
    }

    /**
     * What a build takes along. A bearing or a cart takes everything touching
     * the block in front ({@link #WHOLE}); the linear movers take only what's
     * stuck to it, Create-style: blocks glued together with Super Glue, the
     * neighbours of slime and honey blocks, the rows on a chassis's
     * sticky sides, and torches, carpets, ladders and
     * the like sitting on it. A piston also pushes the blocks lined up in
     * front ({@link #PUSH}); a gantry carriage takes the block on its front.
     */
    public enum Rule {
        WHOLE, PUSH, STUCK
    }

    /** Like {@link #assemble(MachineManager, Block, BlockFace, int, Player, Set)}, choosing what it takes. */
    public static Result assemble(MachineManager manager, Block bearing, BlockFace facing, int maxBlocks, Player player,
                                  Set<MachineType> machinesAllowed, Rule rule) {
        List<Block> found = new ArrayList<>();
        String error = collect(manager, bearing, facing, maxBlocks, machinesAllowed, rule, found);
        if (error != null) return Result.fail(error);
        Result r = lift(manager, bearing, facing, player, found);
        if (r.contraption() != null && rule != Rule.WHOLE) {
            // The glue holding it together goes with it.
            for (Glue.Box g : Glue.of(bearing.getWorld()).take(found)) {
                r.contraption().glue.add(g.shifted(-bearing.getX(), -bearing.getY(), -bearing.getZ()));
            }
        }
        return r;
    }

    /**
     * The offsets (from {@code bearing}) of every block that assembling would
     * take, without taking them: an empty list if there's nothing in front,
     * null if it couldn't be assembled (too big, unloaded).
     */
    public static List<Vector3i> footprint(MachineManager manager, Block bearing, BlockFace facing, int maxBlocks,
                                           Set<MachineType> machinesAllowed, Rule rule) {
        List<Block> found = new ArrayList<>();
        String error = collect(manager, bearing, facing, maxBlocks, machinesAllowed, rule, found);
        if (error != null) return found.isEmpty() && error.equals(NOTHING) ? List.of() : null;
        List<Vector3i> out = new ArrayList<>(found.size());
        for (Block b : found) out.add(new Vector3i(b.getX() - bearing.getX(), b.getY() - bearing.getY(), b.getZ() - bearing.getZ()));
        return out;
    }

    /** What {@link #assemble} says when there's nothing on the front. */
    public static final String NOTHING = "Build something on its front first";

    /** Finds the blocks a build is made of; returns why it can't be assembled, or null. */
    private static String collect(MachineManager manager, Block bearing, BlockFace facing, int maxBlocks,
                                  Set<MachineType> machinesAllowed, Rule rule, List<Block> found) {
        Block start = bearing.getRelative(facing);
        if (!movable(manager, start, machinesAllowed)) return NOTHING;
        World world = bearing.getWorld();
        Glue glue = rule == Rule.WHOLE ? null : Glue.of(world);
        Set<Block> seen = new HashSet<>();
        Deque<Block> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty()) {
            Block b = queue.poll();
            found.add(b);
            if (found.size() > maxBlocks) {
                return rule == Rule.WHOLE
                        ? "Too big: more than " + maxBlocks + " blocks. Is it touching the ground or a wall?"
                        : "Too big: more than " + maxBlocks + " blocks stuck together";
            }
            boolean sticky = glue != null && (b.getType() == Material.SLIME_BLOCK || b.getType() == Material.HONEY_BLOCK);
            Chassis chassis = glue != null && manager.at(b) instanceof Chassis c ? c : null;
            for (BlockFace f : Orient.SIX) {
                boolean pulls = chassis != null && chassis.sticky(f);
                int reach = pulls ? chassis.reach() : 1;
                for (int i = 1; i <= reach; i++) {
                    int nx = b.getX() + f.getModX() * i, ny = b.getY() + f.getModY() * i, nz = b.getZ() + f.getModZ() * i;
                    int ahead = (nx - bearing.getX()) * facing.getModX() + (ny - bearing.getY()) * facing.getModY()
                            + (nz - bearing.getZ()) * facing.getModZ();
                    if (ahead < 1) break; // never reach behind the bearing
                    if (ny < world.getMinHeight() || ny >= world.getMaxHeight()) break;
                    if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                        return "It reaches into an unloaded area";
                    }
                    Block n = world.getBlockAt(nx, ny, nz);
                    if (seen.contains(n)) continue;
                    // Slime and honey stick to their neighbours, but not to what's beyond
                    // the build's front: a pulley's platform resting on the floor mustn't
                    // lift the floor with it. (A chassis has its sides set by the player.)
                    if (glue != null && !pulls && !(chassis != null && manager.at(n) instanceof Chassis)
                            && !(sticky && f != facing) && !glue.joins(b, n) && !attached(b, f, n)
                            && !(rule == Rule.PUSH && f == facing) && !carriageFront(manager, b, f)) {
                        break; // not stuck to this one (another block may still bring it)
                    }
                    if (!movable(manager, n, machinesAllowed)) break;
                    seen.add(n);
                    queue.add(n);
                }
            }
        }
        return null;
    }

    /**
     * Whether {@code n} (the {@code f} side of {@code b}) hangs on {@code b}:
     * a torch, carpet, rail or flower standing on it, or a wall torch, ladder
     * or button on its side.
     */
    private static boolean attached(Block b, BlockFace f, Block n) {
        Material m = n.getType();
        if (m.isAir() || n.isLiquid() || m.isSolid()) return false;
        if (f == BlockFace.UP) return true;
        if (f == BlockFace.DOWN) return n.getBlockData() instanceof org.bukkit.block.data.type.Lantern l && l.isHanging();
        return n.getBlockData() instanceof org.bukkit.block.data.Directional d && d.getFacing() == f;
    }

    /** A gantry carriage carries the block on its front. */
    private static boolean carriageFront(MachineManager manager, Block b, BlockFace f) {
        return manager.at(b) instanceof dev.kinetic.machine.impl.GantryCarriage c && c.facing() == f;
    }

    /** Takes the blocks found out of the world, after asking protection plugins. */
    private static Result lift(MachineManager manager, Block bearing, BlockFace facing, Player player, List<Block> found) {
        if (player != null) {
            for (Block b : found) {
                if (manager.checkBreak(b, player).isCancelled()) {
                    return Result.fail("You can't move the block at " + b.getX() + " " + b.getY() + " " + b.getZ());
                }
            }
        }
        List<Piece> pieces = new ArrayList<>(found.size());
        List<CarriedMachine> machines = new ArrayList<>();
        for (Block b : found) {
            Vector3i offset = new Vector3i(b.getX() - bearing.getX(), b.getY() - bearing.getY(), b.getZ() - bearing.getZ());
            Machine machine = manager.at(b);
            if (machine instanceof Sail sail) {
                pieces.add(new Piece(offset, sail.facing(), sail.color()));
                manager.remove(sail);
                manager.markChunkDirty(sail.pos());
            } else if (machine != null) {
                // A bearing keeps its assembled build (already out of the world)
                // turning; removing it here only takes its displays away.
                Contraption sub = machine instanceof Bearing bearingMachine ? bearingMachine.contraption() : null;
                double angle = machine instanceof Bearing bearingMachine ? bearingMachine.rot() : 0;
                boolean reverse = machine instanceof Windmill windmill && windmill.reversed();
                if (!(machine instanceof Bearing)) machine.onRemoved();
                CarriedMachine carried = new CarriedMachine(offset, machine.type(), machine.facing(), sub, reverse, angle);
                if (machine instanceof Chassis c) carried.settings = c.settings();
                machines.add(carried);
                manager.remove(machine);
                manager.markChunkDirty(machine.pos());
            } else {
                org.bukkit.inventory.Inventory inv = storage(b);
                if (inv != null) {
                    ItemStack[] contents = inv.getContents();
                    for (int i = 0; i < contents.length; i++) if (contents[i] != null) contents[i] = contents[i].clone();
                    inv.clear();
                    pieces.add(new Piece(offset, b.getBlockData(), contents));
                } else {
                    pieces.add(new Piece(offset, b.getBlockData()));
                }
            }
        }
        // Without physics, so torches and the like don't pop off on the way out.
        for (Block b : found) b.setType(Material.AIR, false);
        return new Result(new Contraption(Orient.axisOf(facing), pieces, machines), null);
    }

    /**
     * Puts the blocks back, turned to the nearest quarter turn of {@code angle}.
     * A block whose spot is now taken drops as an item instead.
     */
    public void disassemble(MachineManager manager, Block bearing, double angle) {
        disassemble(manager, bearing, angle, null);
    }

    /** Like {@link #disassemble(MachineManager, Block, double)}; bearings put back keep {@code owner} for their tools. */
    public void disassemble(MachineManager manager, Block bearing, double angle, java.util.UUID owner) {
        despawn();
        int quarters = (int) Math.floorMod(Math.round(angle / 90.0), 4L);
        World world = bearing.getWorld();
        for (Piece p : pieces) {
            Vector3i o = BlockRotation.rotate(p.offset(), axis, quarters);
            int y = bearing.getY() + o.y;
            Block target = world.getBlockAt(bearing.getX() + o.x, Math.max(world.getMinHeight(), Math.min(world.getMaxHeight() - 1, y)), bearing.getZ() + o.z);
            boolean free = y >= world.getMinHeight() && y < world.getMaxHeight()
                    && (target.getType().isAir() || target.isReplaceable())
                    && !MachineType.Shape.isMachineBlock(target.getType());
            if (p.isSail()) {
                BlockFace facing = BlockRotation.rotate(p.sail(), axis, quarters);
                ItemStack item = KItem.SAIL.stack();
                if (p.color() != null) item.setData(DataComponentTypes.DYED_COLOR, DyedItemColor.dyedItemColor(p.color()));
                if (free) manager.place(MachineType.SAIL, target, facing, null, item, m -> m.setFacing(facing));
                else world.dropItemNaturally(target.getLocation().add(0.5, 0.5, 0.5), item);
                continue;
            }
            BlockData data = BlockRotation.rotate(p.data(), axis, quarters);
            if (free) {
                target.setBlockData(data, false);
                org.bukkit.inventory.Inventory inv = p.contents() == null ? null : storage(target);
                if (inv != null) inv.setContents(p.contents());
                else if (p.contents() != null) dropContents(p, target.getLocation().add(0.5, 0.5, 0.5));
            } else {
                Material item = data.getPlacementMaterial();
                if (item.isItem() && !item.isAir()) {
                    world.dropItemNaturally(target.getLocation().add(0.5, 0.5, 0.5), new ItemStack(item));
                }
                dropContents(p, target.getLocation().add(0.5, 0.5, 0.5));
            }
        }
        for (CarriedMachine m : machines) placeBack(manager, m, bearing, quarters, owner);
        if (!glue.isEmpty()) {
            Glue store = Glue.of(world);
            for (Glue.Box g : glue) {
                Vector3i a = BlockRotation.rotate(new Vector3i(g.x1(), g.y1(), g.z1()), axis, quarters);
                Vector3i b = BlockRotation.rotate(new Vector3i(g.x2(), g.y2(), g.z2()), axis, quarters);
                store.add(Glue.Box.of(a.x, a.y, a.z, b.x, b.y, b.z).shifted(bearing.getX(), bearing.getY(), bearing.getZ()));
            }
            glue.clear();
        }
    }

    /** Puts a carried machine back (turned with the rest), with a bearing's build still turning on it. */
    private void placeBack(MachineManager manager, CarriedMachine m, Block anchor, int quarters, java.util.UUID owner) {
        World world = anchor.getWorld();
        Vector3i o = BlockRotation.rotate(m.offset, axis, quarters);
        int y = anchor.getY() + o.y;
        Block target = world.getBlockAt(anchor.getX() + o.x, Math.max(world.getMinHeight(), Math.min(world.getMaxHeight() - 1, y)), anchor.getZ() + o.z);
        boolean free = y >= world.getMinHeight() && y < world.getMaxHeight()
                && (target.getType().isAir() || target.isReplaceable())
                && !MachineType.Shape.isMachineBlock(target.getType());
        if (!free) {
            m.drop(target.getLocation().add(0.5, 0.5, 0.5));
            return;
        }
        BlockFace facing = BlockRotation.rotate(m.facing, axis, quarters);
        Machine placed = manager.place(m.type, target, facing, null, null, x -> {
            x.setFacing(facing);
            if (x instanceof Chassis c) c.setSettings(Chassis.rotate(m.settings, axis, quarters));
        });
        if (placed instanceof Windmill windmill) windmill.setReversed(m.reverse);
        if (placed instanceof Bearing bearingMachine && m.sub != null) {
            // Its build turns around the bearing's axis; turned a quarter or
            // more along with the cart, that axis may now point the other way.
            Vector3f a = Orient.axisVector(m.sub.axis);
            Vector3i turned = BlockRotation.rotate(new Vector3i((int) a.x, (int) a.y, (int) a.z), axis, quarters);
            int sign = turned.x + turned.y + turned.z;
            bearingMachine.attach(m.sub.rotated(axis, quarters), m.angle * sign, owner);
        }
    }

    /** A copy turned by whole quarter turns around {@code around} (its own turning axis turns too). */
    Contraption rotated(Axis around, int quarters) {
        List<Piece> turned = new ArrayList<>(pieces.size());
        for (Piece p : pieces) {
            Vector3i o = BlockRotation.rotate(p.offset(), around, quarters);
            if (p.isSail()) turned.add(new Piece(o, BlockRotation.rotate(p.sail(), around, quarters), p.color()));
            else turned.add(new Piece(o, BlockRotation.rotate(p.data(), around, quarters), p.contents()));
        }
        Vector3f a = Orient.axisVector(axis);
        Vector3i v = BlockRotation.rotate(new Vector3i((int) a.x, (int) a.y, (int) a.z), around, quarters);
        Axis newAxis = v.x != 0 ? Axis.X : v.y != 0 ? Axis.Y : Axis.Z;
        List<CarriedMachine> turnedMachines = new ArrayList<>(machines.size());
        for (CarriedMachine m : machines) turnedMachines.add(m.rotated(around, quarters));
        return new Contraption(newAxis, turned, turnedMachines);
    }

    /** Drops every block (and machine) as items at {@code at}. */
    void dropAll(Location at) {
        World world = at.getWorld();
        for (Piece p : pieces) {
            if (p.isSail()) {
                ItemStack item = KItem.SAIL.stack();
                if (p.color() != null) item.setData(DataComponentTypes.DYED_COLOR, DyedItemColor.dyedItemColor(p.color()));
                world.dropItemNaturally(at, item);
                continue;
            }
            Material item = p.data().getPlacementMaterial();
            if (item.isItem() && !item.isAir()) world.dropItemNaturally(at, new ItemStack(item));
            dropContents(p, at);
        }
        for (CarriedMachine m : machines) m.drop(at);
    }

    private static void dropContents(Piece p, Location at) {
        if (p.contents() == null) return;
        for (ItemStack s : p.contents()) if (s != null && !s.isEmpty()) at.getWorld().dropItemNaturally(at, s);
    }

    // ----------------------------------------------------------------- storage

    /** Whether a chest or barrel rides along (on this build or one turning on it). */
    public boolean hasStorage() {
        for (Piece p : pieces) if (p.contents() != null) return true;
        for (CarriedMachine m : machines) if (m.sub != null && m.sub.hasStorage()) return true;
        return false;
    }

    /** Puts items into the chests and barrels riding along. Returns what didn't fit, or null. */
    public ItemStack store(ItemStack stack) {
        ItemStack left = stack.clone();
        for (Piece p : pieces) {
            if (p.contents() == null) continue;
            ItemStack[] c = p.contents();
            for (int i = 0; i < c.length && left.getAmount() > 0; i++) {
                if (c[i] == null || !c[i].isSimilar(left)) continue;
                int move = Math.min(c[i].getMaxStackSize() - c[i].getAmount(), left.getAmount());
                if (move <= 0) continue;
                c[i].add(move);
                left.subtract(move);
            }
            for (int i = 0; i < c.length && left.getAmount() > 0; i++) {
                if (c[i] != null && !c[i].isEmpty()) continue;
                int move = Math.min(left.getMaxStackSize(), left.getAmount());
                c[i] = left.asQuantity(move);
                left.subtract(move);
            }
            if (left.getAmount() <= 0) return null;
        }
        for (CarriedMachine m : machines) {
            if (m.sub == null) continue;
            left = m.sub.store(left);
            if (left == null) return null;
        }
        return left;
    }

    /** Where drops from tools on this build go: into its chests, the rest on the ground at {@code at}. */
    java.util.function.Consumer<ItemStack> sink(Location at) {
        if (!hasStorage()) return null;
        return s -> {
            ItemStack left = store(s);
            if (left != null) at.getWorld().dropItemNaturally(at, left);
        };
    }

    /** Whether any drills, saws or harvesters ride on it. */
    public boolean hasTools() {
        for (CarriedMachine m : machines) if (m.isTool()) return true;
        return false;
    }

    /**
     * Runs the tools on a bearing's build: each works on what's in front of
     * it at the build's angle {@code angle}. {@code at} is the bearing's
     * centre. Returns true while any is busy breaking a block (the bearing
     * waits for it).
     */
    public boolean workTools(MachineManager manager, Location at, double angle, Player owner, boolean admin,
                             boolean turning, long tick) {
        CarriedMachine.Frame frame = frame(angle);
        java.util.function.Consumer<ItemStack> sink = sink(at);
        boolean working = false;
        for (CarriedMachine m : machines) {
            if (!m.isTool()) continue;
            if (turning || working) {
                working |= m.work(manager, at, frame, owner, admin, tick, sink);
            } else {
                // Not turning: still finish a block already started.
                working |= m.busy() && m.work(manager, at, frame, owner, admin, tick, sink);
            }
            m.rpm = turning || working ? 48 : 0;
        }
        return working;
    }

    /** Turns the carried machines' own parts (drill heads) one tick without sending anything. */
    public void advanceMachines() {
        for (CarriedMachine m : machines) m.advance();
    }

    // ---------------------------------------------------------------- visuals

    private Transformation transformation(Piece p, double angle) {
        return transformation(p, new Quaternionf().fromAxisAngleDeg(Orient.axisVector(axis), (float) angle), shift);
    }

    /** Where a piece is drawn with the whole build turned by {@code q} around the pivot, then moved by {@code shift}. */
    private Transformation transformation(Piece p, Quaternionf q, Vector3f shift) {
        if (p.isSail()) {
            // An item display draws its model around its origin, turned 180
            // degrees around Y (undone on the right, as for machine parts).
            Vector3f centre = new Vector3f(p.offset().x + 0.5f, p.offset().y + 0.5f, p.offset().z + 0.5f)
                    .sub(pivot).rotate(q).add(shift);
            return new Transformation(centre, new Quaternionf(q).mul(Orient.facing(p.sail())), new Vector3f(1),
                    new Quaternionf().rotationY((float) Math.PI));
        }
        // The display draws the block from its origin (the pivot) to +1 on each
        // axis; move that corner to where the block's corner ends up.
        Vector3f corner = new Vector3f(p.offset().x, p.offset().y, p.offset().z).sub(pivot).rotate(q).add(shift);
        return new Transformation(corner, q, new Vector3f(1), new Quaternionf());
    }

    /** Spawns the build around a bearing's centre, with any machines on it. */
    public void spawn(MachineManager manager, Location pivot, double angle) {
        spawn(pivot, null, angle);
        CarriedMachine.Frame frame = frame(angle);
        for (CarriedMachine m : machines) m.spawn(manager, pivot, null, frame);
    }

    /**
     * Spawns the displays as passengers of {@code vehicle}, so the client moves
     * them with it, along with any machines riding too.
     */
    public void spawnRiding(MachineManager manager, org.bukkit.entity.Entity vehicle, double angle) {
        spawn(vehicle.getLocation(), vehicle, new Quaternionf().fromAxisAngleDeg(Orient.axisVector(axis), (float) angle), shift);
        CarriedMachine.Frame frame = frame(angle);
        for (CarriedMachine m : machines) m.spawn(manager, vehicle.getLocation(), vehicle, frame);
    }

    /** Spawns the displays riding {@code vehicle}, turned by {@code q} and moved by {@code shift} (a build on a carried bearing). */
    void spawnRiding(MachineManager manager, org.bukkit.entity.Entity vehicle, Quaternionf q, Vector3f shift) {
        spawn(vehicle.getLocation(), vehicle, q, shift);
        CarriedMachine.Frame frame = new CarriedMachine.Frame(q, new Vector3f(pivot), shift);
        for (CarriedMachine m : machines) m.spawn(manager, vehicle.getLocation(), vehicle, frame);
    }

    private CarriedMachine.Frame frame(double angle) {
        return new CarriedMachine.Frame(new Quaternionf().fromAxisAngleDeg(Orient.axisVector(axis), (float) angle),
                new Vector3f(pivot), new Vector3f(shift));
    }

    private void spawn(Location pivot, org.bukkit.entity.Entity vehicle, double angle) {
        spawn(pivot, vehicle, new Quaternionf().fromAxisAngleDeg(Orient.axisVector(axis), (float) angle), shift);
    }

    private void spawn(Location pivot, org.bukkit.entity.Entity vehicle, Quaternionf q, Vector3f shift) {
        despawn();
        for (Piece p : pieces) {
            Display d;
            if (p.isSail()) {
                d = pivot.getWorld().spawn(pivot, ItemDisplay.class, e -> {
                    e.setItemStack(KItem.modelStack(Sail.PANEL_MODEL, p.color()));
                    e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    setup(e, transformation(p, q, shift));
                });
            } else {
                d = pivot.getWorld().spawn(pivot, BlockDisplay.class, e -> {
                    e.setBlock(p.data());
                    setup(e, transformation(p, q, shift));
                });
            }
            if (vehicle != null) vehicle.addPassenger(d);
            displays.add(d);
        }
    }

    private void setup(Display e, Transformation t) {
        e.setPersistent(false);
        e.setBillboard(Display.Billboard.FIXED);
        e.setShadowRadius(0);
        e.setViewRange(4f);
        e.addScoreboardTag(MachineManager.PART_TAG);
        e.setTransformation(t);
    }

    /**
     * Slides the blocks (not the carried machines: the mover sends those) in a
     * straight line: drawn {@code shift} blocks from where they were
     * assembled, animated over {@code ticks}.
     */
    void slideBlocks(Vector3f shift, int ticks) {
        this.shift.set(shift);
        Quaternionf none = new Quaternionf();
        for (int i = 0; i < displays.size(); i++) {
            Display d = displays.get(i);
            if (d.isValid()) DisplayPart.animate(d, transformation(pieces.get(i), none, this.shift), ticks);
        }
    }

    /** Where the carried machines are with the build moved (not turned) by {@code shift}. */
    CarriedMachine.Frame frameAt(Vector3f shift) {
        return new CarriedMachine.Frame(new Quaternionf(), new Vector3f(pivot), new Vector3f(shift));
    }

    /** Every block's offset from the anchor, carried machines included. */
    public List<Vector3i> cells() {
        List<Vector3i> out = new ArrayList<>(pieces.size() + machines.size());
        for (Piece p : pieces) out.add(p.offset());
        for (CarriedMachine m : machines) out.add(m.offset);
        return out;
    }

    /**
     * Whether every block could be put back {@code d} blocks from where it was
     * assembled: each spot is loaded, inside the world and empty (air, water,
     * grass and the like).
     */
    public boolean fits(Block anchor, Vector3i d) {
        return fits(anchor.getWorld(), anchor.getX() + d.x, anchor.getY() + d.y, anchor.getZ() + d.z, cells());
    }

    /** Whether every one of {@code cells}, counted from (x, y, z), is a free spot. */
    public static boolean fits(World world, int x, int y, int z, List<Vector3i> cells) {
        for (Vector3i c : cells) if (!free(world, x + c.x, y + c.y, z + c.z)) return false;
        return true;
    }

    /** Whether a block could be put at (x, y, z) without replacing anything solid. */
    public static boolean free(World world, int x, int y, int z) {
        if (y < world.getMinHeight() || y >= world.getMaxHeight()) return false;
        if (!world.isChunkLoaded(x >> 4, z >> 4)) return false;
        Block b = world.getBlockAt(x, y, z);
        return (b.getType().isAir() || b.isReplaceable()) && !MachineType.Shape.isMachineBlock(b.getType());
    }

    /** Turns every block (and carried machine) to {@code angle} degrees, animated over {@code ticks}. */
    public void rotate(double angle, int ticks) {
        moveTo(new Quaternionf().fromAxisAngleDeg(Orient.axisVector(axis), (float) angle), shift, ticks);
    }

    /** Sends every block display a new turn and offset, animated over {@code ticks}. */
    void moveTo(Quaternionf q, Vector3f shift, int ticks) {
        for (int i = 0; i < displays.size(); i++) {
            Display d = displays.get(i);
            if (!d.isValid()) continue;
            DisplayPart.animate(d, transformation(pieces.get(i), q, shift), ticks);
        }
        if (machines.isEmpty()) return;
        CarriedMachine.Frame frame = new CarriedMachine.Frame(q, new Vector3f(pivot), shift);
        for (CarriedMachine m : machines) m.pushAhead(frame, ticks);
    }

    /** One tick for the machines on a build turning on a carried bearing, while that bearing stands still. */
    void tickMachines(Quaternionf q, Vector3f shift) {
        CarriedMachine.Frame frame = new CarriedMachine.Frame(q, new Vector3f(pivot), shift);
        for (CarriedMachine m : machines) m.tick(frame);
    }

    /** One tick for the carried machines: they turn at their speed, the build turned to {@code angle}. */
    public void tickMachines(double angle) {
        if (machines.isEmpty()) return;
        CarriedMachine.Frame frame = frame(angle);
        for (CarriedMachine m : machines) m.tick(frame);
    }

    /** Where the carried machines are, for drills and saws to find what's in front of them. */
    public CarriedMachine.Frame machineFrame(double angle) {
        return frame(angle);
    }

    public boolean visualsValid() {
        if (displays.size() != pieces.size()) return false;
        for (Display d : displays) if (!d.isValid()) return false;
        for (CarriedMachine m : machines) if (!m.visualsValid()) return false;
        return true;
    }

    public void despawn() {
        for (Display d : displays) d.remove();
        displays.clear();
        for (CarriedMachine m : machines) m.despawn();
    }

    // ------------------------------------------------------------ persistence

    /** One line per block: {@code dx,dy,dz;block data}. */
    public List<String> serialize() {
        List<String> out = new ArrayList<>(pieces.size());
        for (Piece p : pieces) {
            String what = p.isSail()
                    ? "sail:" + p.sail().name() + ":" + (p.color() == null ? "-" : Integer.toString(p.color().asRGB()))
                    : p.data().getAsString();
            out.add(p.offset().x + "," + p.offset().y + "," + p.offset().z + ";" + what);
            if (p.contents() != null) {
                out.add("+" + java.util.Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(p.contents())));
            }
        }
        for (CarriedMachine m : machines) m.serialize(out);
        for (Glue.Box g : glue) out.add(Glue.line(g));
        return out;
    }

    public static Contraption deserialize(Axis axis, List<String> lines) {
        List<Piece> pieces = new ArrayList<>(lines.size());
        List<CarriedMachine> machines = new ArrayList<>();
        List<Glue.Box> glue = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith(">")) continue; // a carried bearing's build, read with the bearing
            Glue.Box g = Glue.fromLine(line);
            if (g != null) {
                glue.add(g);
                continue;
            }
            if (line.startsWith("+")) {
                // The contents of the chest or barrel on the line before.
                if (!pieces.isEmpty() && pieces.getLast().data() != null) {
                    try {
                        ItemStack[] contents = ItemStack.deserializeItemsFromBytes(java.util.Base64.getDecoder().decode(line.substring(1)));
                        Piece last = pieces.removeLast();
                        pieces.add(new Piece(last.offset(), last.data(), contents));
                    } catch (RuntimeException ignored) {
                        // unreadable contents: the chest comes back empty
                    }
                }
                continue;
            }
            int semi = line.indexOf(';');
            if (semi < 0) continue;
            String[] xyz = line.substring(0, semi).split(",");
            if (xyz.length != 3) continue;
            try {
                Vector3i offset = new Vector3i(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2]));
                String what = line.substring(semi + 1);
                if (what.startsWith("machine:")) {
                    // machine:TYPE:FACING:reverse:angle:settings, then its build as >-lines.
                    String[] parts = what.split(":");
                    MachineType type = MachineType.valueOf(parts[1]);
                    BlockFace facing = CarriedMachine.facingOf(parts[2]);
                    boolean reverse = parts.length > 3 && Boolean.parseBoolean(parts[3]);
                    double angle = parts.length > 4 ? Double.parseDouble(parts[4]) : 0;
                    List<String> subLines = new ArrayList<>();
                    for (int j = i + 1; j < lines.size() && lines.get(j).startsWith(">"); j++) subLines.add(lines.get(j).substring(1));
                    Contraption sub = subLines.isEmpty() ? null : deserialize(Orient.axisOf(facing), subLines);
                    if (CarriedMachine.CARRIABLE.contains(type)) {
                        CarriedMachine m = new CarriedMachine(offset, type, facing, sub, reverse, angle);
                        if (parts.length > 5) m.settings = Integer.parseInt(parts[5]);
                        machines.add(m);
                    }
                    continue;
                }
                if (what.startsWith("sail:")) {
                    String[] parts = what.split(":");
                    Color color = parts.length > 2 && !parts[2].equals("-") ? Color.fromRGB(Integer.parseInt(parts[2])) : null;
                    pieces.add(new Piece(offset, BlockFace.valueOf(parts[1]), color));
                    continue;
                }
                pieces.add(new Piece(offset, Bukkit.createBlockData(what)));
            } catch (IllegalArgumentException ignored) {
                // A block that no longer exists in this version: skip it.
            }
        }
        Contraption c = new Contraption(axis, pieces, machines);
        c.glue.addAll(glue);
        return c;
    }
}
