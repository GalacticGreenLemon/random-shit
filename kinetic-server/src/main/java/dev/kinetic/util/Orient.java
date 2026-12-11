package dev.kinetic.util;

import org.bukkit.Axis;
import org.bukkit.block.BlockFace;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/** Orientation helpers: block faces, axes and the quaternions used to turn models. */
public final class Orient {
    public static final List<BlockFace> SIX = List.of(
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN);
    public static final List<BlockFace> HORIZONTAL = List.of(
            BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST);

    private static final float RIGHT = (float) Math.toRadians(90);

    private Orient() {
    }

    public static Axis axisOf(BlockFace face) {
        if (face.getModX() != 0) return Axis.X;
        if (face.getModY() != 0) return Axis.Y;
        return Axis.Z;
    }

    public static boolean isPositive(BlockFace face) {
        return face.getModX() + face.getModY() + face.getModZ() > 0;
    }

    public static int sign(BlockFace face) {
        return isPositive(face) ? 1 : -1;
    }

    public static BlockFace positiveFace(Axis axis) {
        return switch (axis) {
            case X -> BlockFace.EAST;
            case Y -> BlockFace.UP;
            case Z -> BlockFace.SOUTH;
        };
    }

    public static Vector3f axisVector(Axis axis) {
        return switch (axis) {
            case X -> new Vector3f(1, 0, 0);
            case Y -> new Vector3f(0, 1, 0);
            case Z -> new Vector3f(0, 0, 1);
        };
    }

    public static Vector vector(BlockFace face) {
        return new Vector(face.getModX(), face.getModY(), face.getModZ());
    }

    /** The two unit faces perpendicular to an axis (both positive). */
    public static BlockFace[] perpendicular(Axis axis) {
        return switch (axis) {
            case X -> new BlockFace[]{BlockFace.UP, BlockFace.SOUTH};
            case Y -> new BlockFace[]{BlockFace.EAST, BlockFace.SOUTH};
            case Z -> new BlockFace[]{BlockFace.EAST, BlockFace.UP};
        };
    }

    public static Axis horizontalPerpendicular(Axis axis) {
        return axis == Axis.X ? Axis.Z : Axis.X;
    }

    /** Rotates a model built along +Y so that it lies along the given axis. */
    public static Quaternionf alongAxis(Axis axis) {
        return switch (axis) {
            case Y -> new Quaternionf();
            case X -> new Quaternionf().rotationZ(-RIGHT);
            case Z -> new Quaternionf().rotationX(RIGHT);
        };
    }

    /** Rotates a model built facing +Y so that it faces the given direction. */
    public static Quaternionf facing(BlockFace face) {
        return switch (face) {
            case DOWN -> new Quaternionf().rotationX((float) Math.PI);
            case NORTH -> new Quaternionf().rotationX(-RIGHT);
            case SOUTH -> new Quaternionf().rotationX(RIGHT);
            case EAST -> new Quaternionf().rotationZ(-RIGHT);
            case WEST -> new Quaternionf().rotationZ(RIGHT);
            default -> new Quaternionf();
        };
    }

    /** Rotates a model built facing north (-Z) around Y so it faces the given horizontal direction. */
    public static Quaternionf yaw(BlockFace face) {
        return switch (face) {
            case EAST -> new Quaternionf().rotationY(-RIGHT);
            case SOUTH -> new Quaternionf().rotationY((float) Math.PI);
            case WEST -> new Quaternionf().rotationY(RIGHT);
            default -> new Quaternionf();
        };
    }

    public static BlockFace next(List<BlockFace> cycle, BlockFace current) {
        int i = cycle.indexOf(current);
        return cycle.get((i + 1) % cycle.size());
    }

    public static Axis nextAxis(Axis axis) {
        return switch (axis) {
            case X -> Axis.Y;
            case Y -> Axis.Z;
            case Z -> Axis.X;
        };
    }
}
