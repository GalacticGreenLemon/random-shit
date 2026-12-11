package dev.kinetic.contraption;

import org.bukkit.Axis;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.structure.StructureRotation;
import org.joml.Vector3i;

import java.util.HashSet;
import java.util.Set;

/** Quarter-turn rotations of block offsets and block states, around any axis. */
public final class BlockRotation {
    private BlockRotation() {
    }

    /**
     * Turns {@code v} by {@code quarters} quarter turns around {@code axis},
     * right-handed (the same sense as a positive angle in JOML).
     */
    public static Vector3i rotate(Vector3i v, Axis axis, int quarters) {
        int x = v.x, y = v.y, z = v.z;
        for (int i = 0; i < Math.floorMod(quarters, 4); i++) {
            int nx, ny, nz;
            switch (axis) {
                case X -> {
                    nx = x;
                    ny = -z;
                    nz = y;
                }
                case Y -> {
                    nx = z;
                    ny = y;
                    nz = -x;
                }
                default -> {
                    nx = -y;
                    ny = x;
                    nz = z;
                }
            }
            x = nx;
            y = ny;
            z = nz;
        }
        return new Vector3i(x, y, z);
    }

    public static BlockFace rotate(BlockFace face, Axis axis, int quarters) {
        Vector3i v = rotate(new Vector3i(face.getModX(), face.getModY(), face.getModZ()), axis, quarters);
        for (BlockFace f : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN}) {
            if (f.getModX() == v.x && f.getModY() == v.y && f.getModZ() == v.z) return f;
        }
        return face;
    }

    private static Axis rotate(Axis a, Axis around, int quarters) {
        if (a == around || Math.floorMod(quarters, 2) == 0) return a;
        // A quarter turn swaps the two axes perpendicular to the turning axis.
        for (Axis other : Axis.values()) if (other != a && other != around) return other;
        return a;
    }

    /** A copy of {@code data} turned to match its new position. */
    public static BlockData rotate(BlockData data, Axis axis, int quarters) {
        BlockData d = data.clone();
        int q = Math.floorMod(quarters, 4);
        if (q == 0) return d;
        if (axis == Axis.Y) {
            // A positive turn around +Y is counter-clockwise seen from above.
            d.rotate(switch (q) {
                case 1 -> StructureRotation.COUNTERCLOCKWISE_90;
                case 2 -> StructureRotation.CLOCKWISE_180;
                default -> StructureRotation.CLOCKWISE_90;
            });
            return d;
        }
        if (d instanceof Directional dir) {
            BlockFace next = rotate(dir.getFacing(), axis, q);
            if (dir.getFaces().contains(next)) dir.setFacing(next);
        }
        if (d instanceof Orientable o) {
            Axis next = rotate(o.getAxis(), axis, q);
            if (o.getAxes().contains(next)) o.setAxis(next);
        }
        if (d instanceof MultipleFacing mf) {
            Set<BlockFace> had = new HashSet<>(mf.getFaces());
            for (BlockFace f : mf.getAllowedFaces()) mf.setFace(f, false);
            for (BlockFace f : had) {
                BlockFace next = rotate(f, axis, q);
                if (mf.getAllowedFaces().contains(next)) mf.setFace(next, true);
            }
        }
        return d;
    }
}
