package dev.kinetic.contraption;

import dev.kinetic.item.KItem;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.machine.impl.Sail;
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
    public record Piece(Vector3i offset, BlockData data, BlockFace sail, Color color) {
        Piece(Vector3i offset, BlockData data) {
            this(offset, data, null, null);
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
    private final List<Display> displays = new ArrayList<>();
    /** The point offsets turn around, in block units from the anchor block's corner. */
    private final Vector3f pivot = new Vector3f(0.5f);
    /** Added after turning: where the displays sit relative to the pivot. */
    private final Vector3f shift = new Vector3f();

    private Contraption(Axis axis, List<Piece> pieces) {
        this.axis = axis;
        this.pieces = pieces;
    }

    public List<Piece> pieces() {
        return Collections.unmodifiableList(pieces);
    }

    public int size() {
        return pieces.size();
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

    /** Whether a block can be part of a contraption. */
    private static boolean movable(MachineManager manager, Block b) {
        Material m = b.getType();
        if (m.isAir() || b.isLiquid() || b.isReplaceable()) return false;
        if (MachineType.Shape.isMachineBlock(m)) return manager.at(b) instanceof Sail;
        if (m.getHardness() < 0) return false; // bedrock, barriers, portals, command blocks
        // Chests, signs, banners...: their contents and text would be lost.
        return !(b.getState(false) instanceof TileState);
    }

    /**
     * Collects every block connected to the one in front of the bearing (not
     * going behind the bearing), checks each with protection plugins, then
     * takes them out of the world.
     */
    public static Result assemble(MachineManager manager, Block bearing, BlockFace facing, int maxBlocks, Player player) {
        Block start = bearing.getRelative(facing);
        if (!movable(manager, start)) return Result.fail("Build something on the front of the bearing first");
        World world = bearing.getWorld();
        List<Block> found = new ArrayList<>();
        Set<Block> seen = new HashSet<>();
        Deque<Block> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty()) {
            Block b = queue.poll();
            found.add(b);
            if (found.size() > maxBlocks) {
                return Result.fail("Too big: more than " + maxBlocks + " blocks. Is it touching the ground or a wall?");
            }
            for (BlockFace f : Orient.SIX) {
                int nx = b.getX() + f.getModX(), ny = b.getY() + f.getModY(), nz = b.getZ() + f.getModZ();
                int ahead = (nx - bearing.getX()) * facing.getModX() + (ny - bearing.getY()) * facing.getModY()
                        + (nz - bearing.getZ()) * facing.getModZ();
                if (ahead < 1) continue; // never reach behind the bearing
                if (ny < world.getMinHeight() || ny >= world.getMaxHeight()) continue;
                if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                    return Result.fail("It reaches into an unloaded area");
                }
                Block n = world.getBlockAt(nx, ny, nz);
                if (seen.add(n) && movable(manager, n)) queue.add(n);
            }
        }
        if (player != null) {
            for (Block b : found) {
                if (manager.checkBreak(b, player).isCancelled()) {
                    return Result.fail("You can't move the block at " + b.getX() + " " + b.getY() + " " + b.getZ());
                }
            }
        }
        List<Piece> pieces = new ArrayList<>(found.size());
        for (Block b : found) {
            Vector3i offset = new Vector3i(b.getX() - bearing.getX(), b.getY() - bearing.getY(), b.getZ() - bearing.getZ());
            if (manager.at(b) instanceof Sail sail) {
                pieces.add(new Piece(offset, null, sail.facing(), sail.color()));
                manager.remove(sail);
                manager.markChunkDirty(sail.pos());
            } else {
                pieces.add(new Piece(offset, b.getBlockData()));
            }
        }
        // Without physics, so torches and the like don't pop off on the way out.
        for (Block b : found) b.setType(Material.AIR, false);
        return new Result(new Contraption(Orient.axisOf(facing), pieces), null);
    }

    /**
     * Puts the blocks back, turned to the nearest quarter turn of {@code angle}.
     * A block whose spot is now taken drops as an item instead.
     */
    public void disassemble(MachineManager manager, Block bearing, double angle) {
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
            } else {
                Material item = data.getPlacementMaterial();
                if (item.isItem() && !item.isAir()) {
                    world.dropItemNaturally(target.getLocation().add(0.5, 0.5, 0.5), new ItemStack(item));
                }
            }
        }
    }

    // ---------------------------------------------------------------- visuals

    private Transformation transformation(Piece p, double angle) {
        Quaternionf q = new Quaternionf().fromAxisAngleDeg(Orient.axisVector(axis), (float) angle);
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

    public void spawn(Location pivot, double angle) {
        spawn(pivot, null, angle);
    }

    /** Spawns the displays as passengers of {@code vehicle}, so the client moves them with it. */
    public void spawnRiding(org.bukkit.entity.Entity vehicle, double angle) {
        spawn(vehicle.getLocation(), vehicle, angle);
    }

    private void spawn(Location pivot, org.bukkit.entity.Entity vehicle, double angle) {
        despawn();
        for (Piece p : pieces) {
            Display d;
            if (p.isSail()) {
                d = pivot.getWorld().spawn(pivot, ItemDisplay.class, e -> {
                    e.setItemStack(KItem.modelStack(Sail.PANEL_MODEL, p.color()));
                    e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    setup(e, p, angle);
                });
            } else {
                d = pivot.getWorld().spawn(pivot, BlockDisplay.class, e -> {
                    e.setBlock(p.data());
                    setup(e, p, angle);
                });
            }
            if (vehicle != null) vehicle.addPassenger(d);
            displays.add(d);
        }
    }

    private void setup(Display e, Piece p, double angle) {
        e.setPersistent(false);
        e.setBillboard(Display.Billboard.FIXED);
        e.setShadowRadius(0);
        e.setViewRange(4f);
        e.addScoreboardTag(MachineManager.PART_TAG);
        e.setTransformation(transformation(p, angle));
    }

    /** Turns every block to {@code angle} degrees, animated over {@code ticks}. */
    public void rotate(double angle, int ticks) {
        for (int i = 0; i < displays.size(); i++) {
            Display d = displays.get(i);
            if (!d.isValid()) continue;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(ticks);
            d.setTransformation(transformation(pieces.get(i), angle));
        }
    }

    public boolean visualsValid() {
        if (displays.size() != pieces.size()) return false;
        for (Display d : displays) if (!d.isValid()) return false;
        return true;
    }

    public void despawn() {
        for (Display d : displays) d.remove();
        displays.clear();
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
        }
        return out;
    }

    public static Contraption deserialize(Axis axis, List<String> lines) {
        List<Piece> pieces = new ArrayList<>(lines.size());
        for (String line : lines) {
            int semi = line.indexOf(';');
            if (semi < 0) continue;
            String[] xyz = line.substring(0, semi).split(",");
            if (xyz.length != 3) continue;
            try {
                Vector3i offset = new Vector3i(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2]));
                String what = line.substring(semi + 1);
                if (what.startsWith("sail:")) {
                    String[] parts = what.split(":");
                    Color color = parts.length > 2 && !parts[2].equals("-") ? Color.fromRGB(Integer.parseInt(parts[2])) : null;
                    pieces.add(new Piece(offset, null, BlockFace.valueOf(parts[1]), color));
                    continue;
                }
                pieces.add(new Piece(offset, Bukkit.createBlockData(what)));
            } catch (IllegalArgumentException ignored) {
                // A block that no longer exists in this version: skip it.
            }
        }
        return new Contraption(axis, pieces);
    }
}
