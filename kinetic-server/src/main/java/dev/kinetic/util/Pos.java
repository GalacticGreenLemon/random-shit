package dev.kinetic.util;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.UUID;

/** An immutable block position in a specific world. */
public record Pos(UUID world, int x, int y, int z) {

    public static Pos of(Block block) {
        return new Pos(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
    }

    public Pos rel(BlockFace face) {
        return new Pos(world, x + face.getModX(), y + face.getModY(), z + face.getModZ());
    }

    public Pos rel(BlockFace face, int distance) {
        return new Pos(world, x + face.getModX() * distance, y + face.getModY() * distance, z + face.getModZ() * distance);
    }

    public Pos add(int dx, int dy, int dz) {
        return new Pos(world, x + dx, y + dy, z + dz);
    }

    public World bukkitWorld() {
        return Bukkit.getWorld(world);
    }

    public Block block() {
        return bukkitWorld().getBlockAt(x, y, z);
    }

    public Location center() {
        return new Location(bukkitWorld(), x + 0.5, y + 0.5, z + 0.5);
    }

    public ChunkPos chunk() {
        return new ChunkPos(world, x >> 4, z >> 4);
    }

    public record ChunkPos(UUID world, int cx, int cz) {
    }
}
