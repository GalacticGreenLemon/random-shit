package dev.kinetic.contraption;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Super glue: boxes of blocks that stick together. Pistons, pulleys and
 * gantries take a whole glued box along with the block they move; the glue
 * moves with them. Stored per world.
 */
public final class Glue {
    /** A glued box, corners included. */
    public record Box(int x1, int y1, int z1, int x2, int y2, int z2) {
        public static Box of(int ax, int ay, int az, int bx, int by, int bz) {
            return new Box(Math.min(ax, bx), Math.min(ay, by), Math.min(az, bz),
                    Math.max(ax, bx), Math.max(ay, by), Math.max(az, bz));
        }

        public boolean contains(int x, int y, int z) {
            return x >= x1 && x <= x2 && y >= y1 && y <= y2 && z >= z1 && z <= z2;
        }

        public boolean contains(Block b) {
            return contains(b.getX(), b.getY(), b.getZ());
        }

        public int volume() {
            return (x2 - x1 + 1) * (y2 - y1 + 1) * (z2 - z1 + 1);
        }

        public Box shifted(int dx, int dy, int dz) {
            return new Box(x1 + dx, y1 + dy, z1 + dz, x2 + dx, y2 + dy, z2 + dz);
        }

        String serialize() {
            return x1 + "," + y1 + "," + z1 + "," + x2 + "," + y2 + "," + z2;
        }

        static Box parse(String s) {
            String[] p = s.split(",");
            if (p.length != 6) return null;
            try {
                return Box.of(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()),
                        Integer.parseInt(p[3].trim()), Integer.parseInt(p[4].trim()), Integer.parseInt(p[5].trim()));
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    private static final NamespacedKey KEY = new NamespacedKey("kinetic", "glue");
    private static final Map<UUID, Glue> WORLDS = new HashMap<>();

    private final UUID world;
    private final List<Box> boxes = new ArrayList<>();

    private Glue(UUID world) {
        this.world = world;
    }

    /** The glue in {@code w} (read from the world the first time). */
    public static Glue of(World w) {
        return WORLDS.computeIfAbsent(w.getUID(), id -> {
            Glue g = new Glue(id);
            List<String> lines = w.getPersistentDataContainer().get(KEY, PersistentDataType.LIST.strings());
            if (lines != null) {
                for (String line : lines) {
                    Box b = Box.parse(line);
                    if (b != null) g.boxes.add(b);
                }
            }
            return g;
        });
    }

    /** Forgets what was read (the plugin is stopping); the worlds keep their copy. */
    public static void clear() {
        WORLDS.clear();
    }

    public List<Box> boxes() {
        return Collections.unmodifiableList(boxes);
    }

    /** Whether {@code a} and {@code b} are glued to each other (inside the same box). */
    public boolean joins(Block a, Block b) {
        for (Box box : boxes) if (box.contains(a) && box.contains(b)) return true;
        return false;
    }

    /** The box {@code b} is in, or null. */
    public Box at(Block b) {
        for (Box box : boxes) if (box.contains(b)) return box;
        return null;
    }

    public void add(Box box) {
        boxes.add(box);
        save();
    }

    public void remove(Box box) {
        boxes.remove(box);
        save();
    }

    /** Takes out every box holding one of {@code blocks} (they ride along with a build). */
    public List<Box> take(Collection<Block> blocks) {
        List<Box> out = new ArrayList<>();
        for (Box box : boxes) {
            for (Block b : blocks) {
                if (box.contains(b)) {
                    out.add(box);
                    break;
                }
            }
        }
        if (!out.isEmpty()) {
            boxes.removeAll(out);
            save();
        }
        return out;
    }

    private void save() {
        World w = Bukkit.getWorld(world);
        if (w == null) return;
        List<String> lines = new ArrayList<>(boxes.size());
        for (Box b : boxes) lines.add(b.serialize());
        if (lines.isEmpty()) w.getPersistentDataContainer().remove(KEY);
        else w.getPersistentDataContainer().set(KEY, PersistentDataType.LIST.strings(), lines);
    }

    /** One line of a build's saved form: {@code glue:x1,y1,z1,x2,y2,z2} (offsets from its anchor). */
    static String line(Box offsets) {
        return "glue:" + offsets.serialize();
    }

    static Box fromLine(String line) {
        return line.startsWith("glue:") ? Box.parse(line.substring(5)) : null;
    }
}
