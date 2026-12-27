package dev.kinetic.ponder;

import dev.kinetic.item.KItem;
import dev.kinetic.machine.MachineType;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.inventory.ItemStack;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A ponder scene: a little stage and a script of steps played on it. Each
 * builder call adds a step; a step does something and says how many ticks
 * to wait before the next one. Positions are in scene blocks: x across,
 * z towards the viewer, y up from the floor.
 */
public final class Scene {
    /** One step of the script; returns the ticks to wait after it. */
    interface Step {
        int run(Session s);
    }

    private final String title;
    private final int width;
    private final int depth;
    private float scale = 0.65f;
    private final List<Step> steps = new ArrayList<>();

    Scene(String title, int width, int depth) {
        this.title = title;
        this.width = width;
        this.depth = depth;
    }

    public String title() {
        return title;
    }

    int width() {
        return width;
    }

    int depth() {
        return depth;
    }

    float scale() {
        return scale;
    }

    List<Step> steps() {
        return steps;
    }

    Scene scale(float scale) {
        this.scale = scale;
        return this;
    }

    private Scene step(Step s) {
        steps.add(s);
        return this;
    }

    static Vector3f v(float x, float y, float z) {
        return new Vector3f(x, y, z);
    }

    private static BlockData data(String s) {
        return Bukkit.createBlockData(s.contains(":") ? s : "minecraft:" + s);
    }

    // ------------------------------------------------------------------ stage

    /** The checkered plate the scene stands on. */
    Scene floor() {
        return step(s -> {
            BlockData a = Material.SMOOTH_STONE.createBlockData();
            BlockData b = Material.CALCITE.createBlockData();
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < depth; z++) {
                    s.block(null, (x + z) % 2 == 0 ? a : b, v(x, -0.15f, z), v(1, 0.15f, 1), false);
                }
            }
            s.sound(Sound.BLOCK_STONE_PLACE, 1.2f);
            return 8;
        });
    }

    Scene idle(int ticks) {
        return step(s -> ticks);
    }

    /** A caption pointing at a point, held for {@code ticks}. */
    Scene say(String text, float x, float y, float z, int ticks) {
        return step(s -> {
            s.caption(text, v(x, y, z));
            s.sound(Sound.UI_BUTTON_CLICK, 1.6f);
            return ticks;
        });
    }

    Scene unsay() {
        return step(s -> {
            s.caption(null, null);
            return 0;
        });
    }

    Scene place(String id, MachineType type, int x, int y, int z, BlockFace facing) {
        return place(id, type, x, y, z, facing, 0);
    }

    /** A machine dropping into place (turning at {@code rpm} once it's down, if it turns). */
    Scene place(String id, MachineType type, int x, int y, int z, BlockFace facing, double rpm) {
        return step(s -> {
            Session.MachineThing m = s.machine(id, type, v(x, y, z), facing, rpm);
            m.rpm = 0;
            s.later(() -> s.later(() -> m.rpm = rpm));
            s.sound(Sound.BLOCK_METAL_PLACE, 1f);
            return 4;
        });
    }

    /** Part of a belt connected between shafts (see {@link dev.kinetic.machine.impl.Conveyor#joinBelt}). */
    Scene belt(String id, int x, int y, int z, BlockFace facing, int part, int slope, double rpm) {
        return step(s -> {
            Session.MachineThing m = s.machine(id, MachineType.CONVEYOR, v(x, y, z), facing, rpm,
                    c -> ((dev.kinetic.machine.impl.Conveyor) c).joinBelt(1, part, slope, facing));
            m.rpm = rpm;
            s.sound(Sound.BLOCK_WOOL_PLACE, 1f);
            return 2;
        });
    }

    Scene block(String id, Material m, int x, int y, int z) {
        return block(id, m.createBlockData(), x, y, z);
    }

    Scene block(String id, String data, int x, int y, int z) {
        return step(s -> {
            s.block(id, data(data), v(x, y, z), v(1, 1, 1), true);
            s.sound(Sound.BLOCK_STONE_PLACE, 1f);
            return 3;
        });
    }

    Scene block(String id, BlockData data, int x, int y, int z) {
        return step(s -> {
            s.block(id, data, v(x, y, z), v(1, 1, 1), true);
            s.sound(Sound.BLOCK_STONE_PLACE, 1f);
            return 3;
        });
    }

    /** A box from (x1,y1,z1) to (x2,y2,z2), each block named {@code prefix} plus a number. */
    Scene blocks(String prefix, String data, int x1, int y1, int z1, int x2, int y2, int z2) {
        return step(s -> {
            BlockData d = data(data);
            int i = 0;
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
                    for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                        s.block(prefix + i++, d, v(x, y, z), v(1, 1, 1), true);
                    }
                }
            }
            s.sound(Sound.BLOCK_STONE_PLACE, 0.9f);
            return 4;
        });
    }

    /** A block of any size, not dropped in (water, a cart body). */
    Scene cube(String id, String data, Vector3f corner, Vector3f size) {
        return step(s -> {
            s.block(id, data(data), corner, size, false);
            return 0;
        });
    }

    Scene swap(String id, String data) {
        return step(s -> {
            if (s.get(id) instanceof Session.BlockThing b) {
                b.set(data(data));
                s.crumbs(new Vector3f(b.corner).add(0.5f, 0.5f, 0.5f), b.d.getBlock());
            }
            return 0;
        });
    }

    /** Breaks a block, with bits flying. */
    Scene breaks(String... ids) {
        return step(s -> {
            for (String id : ids) {
                if (s.get(id) instanceof Session.BlockThing b) {
                    s.crumbs(new Vector3f(b.corner).add(0.5f, 0.5f, 0.5f), b.d.getBlock());
                    s.sound(b.d.getBlock().getSoundGroup().getBreakSound(), 1f);
                }
                s.remove(id);
            }
            return 0;
        });
    }

    Scene remove(String... ids) {
        return step(s -> {
            for (String id : ids) s.remove(id);
            return 0;
        });
    }

    Scene spin(double rpm, String... ids) {
        return step(s -> {
            for (String id : ids) if (s.get(id) instanceof Session.MachineThing m) m.rpm = rpm;
            return 0;
        });
    }

    Scene glow(boolean on, String... ids) {
        return glow(on ? Color.fromRGB(0xFFD34E) : null, ids);
    }

    /** Outlines things in a colour, or clears the outline when {@code color} is null. */
    Scene glow(Color color, String... ids) {
        return step(s -> {
            for (String id : ids) {
                Session.Thing t = s.get(id);
                if (t != null) t.glow(color);
            }
            return 0;
        });
    }

    /** Swings a mechanical arm's claw to a point (doesn't wait). */
    Scene arm(String id, float x, float y, float z, int ticks) {
        return step(s -> {
            if (s.get(id) instanceof Session.MachineThing m) m.armTo(v(x, y, z), ticks);
            return 0;
        });
    }

    // ------------------------------------------------------------------ items

    Scene item(String id, Material m, float x, float y, float z) {
        return item(id, new ItemStack(m), x, y, z);
    }

    Scene item(String id, ItemStack stack, float x, float y, float z) {
        return step(s -> {
            s.item(id, stack, v(x, y, z));
            return 0;
        });
    }

    /** An item shown large, as the subject of the scene. */
    Scene showcase(String id, ItemStack stack, float x, float y, float z) {
        return step(s -> {
            s.item(id, stack, v(x, y, z), 4f);
            return 0;
        });
    }

    /** Moves a loose item, over {@code ticks} (doesn't wait). */
    Scene move(String id, float x, float y, float z, int ticks) {
        return step(s -> {
            if (s.get(id) instanceof Session.ItemThing i) i.moveTo(v(x, y, z), ticks);
            return 0;
        });
    }

    Scene becomes(String id, ItemStack stack) {
        return step(s -> {
            if (s.get(id) instanceof Session.ItemThing i) i.set(stack);
            return 0;
        });
    }

    Scene becomes(String id, Material m) {
        return becomes(id, new ItemStack(m));
    }

    /** What a machine part shows (a deployer's held item, a depot's or basin's contents). */
    Scene shows(String id, int part, ItemStack stack) {
        return step(s -> {
            if (s.get(id) instanceof Session.MachineThing m) m.showItem(part, stack);
            return 0;
        });
    }

    Scene shows(String id, int part, Material m) {
        return shows(id, part, m == null ? null : new ItemStack(m));
    }

    /** Swaps the model of a machine part (a funnel flipping, an assembler powered). */
    Scene model(String id, int part, String model) {
        return shows(id, part, KItem.modelStack(model));
    }

    /** Slides a machine part (a press head, a deployer arm) by an offset from where it starts. */
    Scene part(String id, int part, float dx, float dy, float dz, int ticks) {
        return step(s -> {
            if (s.get(id) instanceof Session.MachineThing m) m.movePart(part, v(dx, dy, dz), ticks);
            return 0;
        });
    }

    /** Runs a piston's or pulley's head out to {@code x} blocks, stretching its pole or rope (doesn't wait). */
    Scene extend(String id, double x, int ticks) {
        return step(s -> {
            if (s.get(id) instanceof Session.MachineThing m) m.extend(x, ticks);
            return 0;
        });
    }

    Scene puff(Particle particle, float x, float y, float z, int n) {
        return step(s -> {
            s.puff(v(x, y, z), particle, n);
            return 0;
        });
    }

    Scene sound(Sound sound, float pitch) {
        return step(s -> {
            s.sound(sound, pitch);
            return 0;
        });
    }

    // ----------------------------------------------------------------- groups

    /** Makes things into a group turning around {@code pivot} on {@code axis}. */
    Scene group(String gid, Vector3f pivot, Vector3f axis, String... ids) {
        return step(s -> {
            Session.Group g = s.group(gid);
            g.pivot.set(pivot);
            g.axis.set(axis);
            join(s, g, ids);
            return 0;
        });
    }

    /** Adds things to a group, where they stand now. */
    Scene join(String gid, String... ids) {
        return step(s -> {
            join(s, s.group(gid), ids);
            return 0;
        });
    }

    private static void join(Session s, Session.Group g, String[] ids) {
        for (String id : ids) {
            Session.Thing t = s.get(id);
            if (t == null || t.group == g) continue;
            t.shift(new Vector3f(g.offset).negate());
            t.group = g;
            g.members.add(t);
        }
    }

    Scene turn(String gid, double rpm) {
        return step(s -> {
            s.group(gid).rpm = rpm;
            return 0;
        });
    }

    /** Stops a turning group on its nearest quarter turn. */
    Scene settle(String gid) {
        return step(s -> {
            Session.Group g = s.group(gid);
            g.rpm = 0;
            g.angle = Math.round(g.angle / 90.0) * 90.0;
            g.pushAll(6);
            return 6;
        });
    }

    /** Slides a group by an offset over {@code ticks} (doesn't wait). */
    Scene slide(String gid, float dx, float dy, float dz, int ticks) {
        return step(s -> {
            Session.Group g = s.group(gid);
            g.offset.add(dx, dy, dz);
            g.pushAll(ticks);
            return 0;
        });
    }

    Scene run(Consumer<Session> action) {
        return step(s -> {
            action.accept(s);
            return 0;
        });
    }
}
