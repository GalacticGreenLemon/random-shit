package dev.kinetic.ponder;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.machine.Network;
import dev.kinetic.util.Pos;
import io.papermc.paper.math.Position;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * One player watching one scene: a small stage of display entities floating
 * in front of them that only they can see. Everything sits at one anchor
 * point turned to face the player, and is placed by its transformation, so
 * it all moves smoothly (the client interpolates transformations).
 */
public final class Session {
    final Plugin plugin;
    final MachineManager manager;
    final Player player;
    final Scene scene;
    private Location anchor;
    private final Quaternionf yawRot = new Quaternionf();
    private final Vector3f center = new Vector3f();
    /** Which way the player was looking when the stage was put down. */
    private double viewX;
    private double viewZ;

    private final Map<String, Thing> named = new HashMap<>();
    private final List<Thing> things = new ArrayList<>();
    private final Map<String, Group> groups = new HashMap<>();
    private final List<Runnable> nextTick = new ArrayList<>();
    private TextThing caption;
    private static final BlockData AIR = Material.AIR.createBlockData();
    private final List<Position> hiddenBlocks = new ArrayList<>();
    private final List<Entity> hiddenEntities = new ArrayList<>();
    private int step;
    private int wait;
    private int ticks;
    private boolean finished;
    private final BossBar bar;
    private int auto;

    Session(Plugin plugin, MachineManager manager, Player player, Scene scene) {
        this.plugin = plugin;
        this.manager = manager;
        this.player = player;
        this.scene = scene;
        this.bar = BossBar.bossBar(Component.text(scene.title()), 0f, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_10);
        place();
        player.showBossBar(bar);
    }

    /** Puts the stage in front of the player, at a slight angle so it reads as 3D. */
    private void place() {
        Location eye = player.getEyeLocation();
        float yaw = eye.getYaw();
        double rad = Math.toRadians(yaw);
        double fx = -Math.sin(rad), fz = Math.cos(rad);
        viewX = fx;
        viewZ = fz;
        float depth = scene.depth() * scene.scale();
        double dist = 2.3 + depth / 2;
        anchor = new Location(player.getWorld(), eye.getX() + fx * dist, eye.getY() - 1.45, eye.getZ() + fz * dist);
        // The scene's +Z faces the player, turned 30 degrees for a three-quarter view.
        float sceneYaw = yaw + 180 - 30;
        anchor.setYaw(sceneYaw);
        anchor.setPitch(0);
        yawRot.rotationY((float) Math.toRadians(-sceneYaw));
        center.set(scene.width() / 2f, 0, scene.depth() / 2f);
        clearView();
    }

    Location anchor() {
        return anchor;
    }

    /**
     * The stage is drawn in the world, so blocks and machines where it stands
     * (or between it and the player's eyes) would hide it. Clears them from
     * this player's view only, the way a ponder screen shows nothing else;
     * the world itself is untouched, and they come back when the scene ends.
     */
    private void clearView() {
        World world = anchor.getWorld();
        Map<Position, BlockData> fake = new LinkedHashMap<>();
        Location eye = player.getEyeLocation();
        Location feet = player.getLocation();
        double r = Math.max(scene.width(), scene.depth()) * scene.scale() * 0.71 + 0.3;
        double ax = anchor.getX(), ay = anchor.getY(), az = anchor.getZ();
        for (int y = (int) Math.floor(ay); y <= (int) Math.floor(ay + 3.2); y++) {
            for (int x = (int) Math.floor(ax - r); x <= (int) Math.floor(ax + r); x++) {
                for (int z = (int) Math.floor(az - r); z <= (int) Math.floor(az + r); z++) {
                    hide(world, x, y, z, ay, feet, fake);
                }
            }
        }
        // A widening corridor from the eyes to the middle of the stage.
        double tx = ax, ty = ay + 0.9, tz = az;
        double dx = tx - eye.getX(), dy = ty - eye.getY(), dz = tz - eye.getZ();
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double sx = -dz / len, sz = dx / len;
        for (double t = 1.0; t < len; t += 0.3) {
            double f = t / len;
            double cx = eye.getX() + dx * f, cy = eye.getY() + dy * f, cz = eye.getZ() + dz * f;
            double hw = 0.3 + f * r * 0.8;
            for (double u = -hw; u <= hw + 1e-6; u += 0.45) {
                for (double v = -hw * 0.7; v <= hw * 0.7 + 1e-6; v += 0.45) {
                    hide(world, (int) Math.floor(cx + sx * u), (int) Math.floor(cy + v), (int) Math.floor(cz + sz * u), ay, feet, fake);
                }
            }
        }
        if (!fake.isEmpty()) {
            player.sendMultiBlockChange(fake);
            hiddenBlocks.addAll(fake.keySet());
        }
        BoundingBox box = new BoundingBox(ax - r, ay - 0.2, az - r, ax + r, ay + 3.2, az + r);
        for (Entity e : world.getNearbyEntities(box)) {
            if (e instanceof Display && e.isVisibleByDefault()) {
                player.hideEntity(plugin, e);
                hiddenEntities.add(e);
            }
        }
    }

    private static void hide(World world, int x, int y, int z, double floor, Location feet, Map<Position, BlockData> fake) {
        // Never the ground the stage stands on,
        if (y + 1 <= floor + 0.05) return;
        // nor the blocks the player stands in.
        if (Math.abs(x + 0.5 - feet.getX()) < 1.3 && Math.abs(z + 0.5 - feet.getZ()) < 1.3
                && y >= feet.getBlockY() - 1 && y <= feet.getBlockY() + 2) return;
        Block b = world.getBlockAt(x, y, z);
        if (b.getType().isAir()) return;
        fake.putIfAbsent(Position.block(x, y, z), AIR);
    }

    /** Shows the player the real world again where the stage was. */
    private void restoreView() {
        if (player.isOnline() && player.getWorld() == anchor.getWorld()) {
            Map<Position, BlockData> real = new LinkedHashMap<>();
            for (Position pos : hiddenBlocks) {
                real.put(pos, anchor.getWorld().getBlockAt(pos.blockX(), pos.blockY(), pos.blockZ()).getBlockData());
            }
            if (!real.isEmpty()) player.sendMultiBlockChange(real);
        }
        if (player.isOnline()) {
            for (Entity e : hiddenEntities) {
                if (e.isValid()) player.showEntity(plugin, e);
            }
        }
        hiddenBlocks.clear();
        hiddenEntities.clear();
    }

    // ------------------------------------------------------------------ running

    /** Runs one tick; false once the player has left the scene behind. */
    boolean tick() {
        if (!player.isOnline() || player.getWorld() != anchor.getWorld()
                || player.getLocation().distanceSquared(anchor) > 24 * 24) {
            return false;
        }
        ticks++;
        if (!nextTick.isEmpty()) {
            List<Runnable> run = new ArrayList<>(nextTick);
            nextTick.clear();
            run.forEach(Runnable::run);
        }
        for (Thing t : things) t.tick();
        for (Group g : groups.values()) g.tick();
        if (wait > 0) wait--;
        while (wait == 0 && step < scene.steps().size()) {
            wait = Math.max(0, scene.steps().get(step++).run(this));
        }
        if (step >= scene.steps().size() && wait == 0 && !finished) {
            finished = true;
            auto = 20 * 30;
            Ponder.controls(player, true);
        }
        bar.progress(Math.min(1f, (float) step / Math.max(1, scene.steps().size())));
        if (finished && --auto <= 0) return false;
        return true;
    }

    /** Skips the current wait. */
    void next() {
        wait = 0;
    }

    void replay() {
        clear();
        step = 0;
        wait = 0;
        finished = false;
        place();
    }

    void close() {
        clear();
        player.hideBossBar(bar);
    }

    private void clear() {
        restoreView();
        for (Thing t : things) t.remove();
        things.clear();
        named.clear();
        groups.clear();
        nextTick.clear();
        caption = null;
    }

    void later(Runnable r) {
        nextTick.add(r);
    }

    // --------------------------------------------------------------- the stage

    Thing get(String id) {
        return named.get(id);
    }

    void add(String id, Thing t) {
        if (id != null) {
            Thing old = named.put(id, t);
            if (old != null) {
                old.remove();
                things.remove(old);
            }
        }
        things.add(t);
    }

    void remove(String id) {
        Thing t = named.remove(id);
        if (t != null) {
            t.remove();
            things.remove(t);
            for (Group g : groups.values()) g.members.remove(t);
        }
    }

    Group group(String id) {
        return groups.computeIfAbsent(id, k -> new Group());
    }

    void caption(String text, Vector3f at) {
        if (caption != null) {
            caption.remove();
            things.remove(caption);
        }
        caption = text == null ? null : new TextThing(text, at);
        if (caption != null) things.add(caption);
    }

    void sound(Sound s, float pitch) {
        player.playSound(anchor, s, 0.5f, pitch);
    }

    /** Block-breaking bits at a scene point. */
    void crumbs(Vector3f at, BlockData data) {
        Location l = world(at);
        player.spawnParticle(Particle.BLOCK, l, 12, 0.15, 0.15, 0.15, 0, data);
    }

    void puff(Vector3f at, Particle particle, int n) {
        player.spawnParticle(particle, world(at), n, 0.1, 0.1, 0.1, 0.01);
    }

    /** A world point in scene blocks (the reverse of {@link #world}). */
    Vector3f scenePoint(Location l) {
        Vector3f v = new Vector3f((float) (l.getX() - anchor.getX()), (float) (l.getY() - anchor.getY()), (float) (l.getZ() - anchor.getZ()));
        new Quaternionf(yawRot).conjugate().transform(v);
        return v.div(scene.scale()).add(center);
    }

    /** A scene point (in scene blocks) in the world. */
    Location world(Vector3f p) {
        Vector3f v = new Vector3f(p).sub(center).mul(scene.scale());
        yawRot.transform(v);
        return anchor.clone().add(v.x, v.y, v.z);
    }

    private <T extends Display> T spawn(Class<T> type, Consumer<T> setup) {
        T d = anchor.getWorld().spawn(anchor, type, e -> {
            e.setVisibleByDefault(false);
            e.setPersistent(false);
            e.setBrightness(new Display.Brightness(15, 15));
            e.setShadowRadius(0);
            e.setViewRange(2f);
            setup.accept(e);
        });
        player.showEntity(plugin, d);
        return d;
    }

    /** Puts a scene-space transformation (before the scene's own scale) on the stage. */
    private Transformation staged(Vector3f translation, Quaternionf left, Vector3f scale, Quaternionf right) {
        Vector3f t = new Vector3f(translation).sub(center).mul(scene.scale());
        return new Transformation(t, left, new Vector3f(scale).mul(scene.scale()), right);
    }

    private static void push(Display d, Transformation t, int ticks) {
        DisplayPart.animate(d, t, ticks);
    }

    // ------------------------------------------------------------------ things

    /** Something on the stage. */
    abstract class Thing {
        Group group;

        void tick() {
        }

        abstract void push(int ticks);

        abstract void remove();

        void glow(Color color) {
        }

        /** Moves where it stands (without sending anything). */
        abstract void shift(Vector3f by);
    }

    /** Several things turning together around a pivot, and moving together. */
    final class Group {
        final List<Thing> members = new ArrayList<>();
        final Vector3f pivot = new Vector3f();
        final Vector3f axis = new Vector3f(0, 1, 0);
        final Vector3f offset = new Vector3f();
        double angle;
        double rpm;
        private int until;

        Quaternionf rotation(double a) {
            return new Quaternionf().fromAxisAngleDeg(axis, (float) a);
        }

        /** Where a point of a member is, with the group turned to {@code a}. */
        Vector3f apply(Vector3f p, double a) {
            Vector3f v = new Vector3f(p).sub(pivot);
            rotation(a).transform(v);
            return v.add(pivot).add(offset);
        }

        void tick() {
            double perTick = rpm * Network.DEGREES_PER_TICK_PER_RPM;
            if (perTick == 0) return;
            angle = (angle + perTick) % 360000;
            if (--until > 0) return;
            int interval = (int) Math.max(1, Math.min(20, Math.floor(12 / Math.abs(perTick))));
            double saved = angle;
            angle += perTick * interval;
            for (Thing t : members) t.push(interval);
            angle = saved;
            until = interval;
        }

        void pushAll(int ticks) {
            for (Thing t : members) t.push(ticks);
        }
    }

    /** One block, possibly not a whole one (a thin plate, a line). */
    final class BlockThing extends Thing {
        final BlockDisplay d;
        final Vector3f corner;
        final Vector3f size;

        BlockThing(BlockData data, Vector3f corner, Vector3f size, boolean dropIn) {
            this.corner = new Vector3f(corner);
            this.size = new Vector3f(size);
            Vector3f start = dropIn ? new Vector3f(corner).add(0, 0.7f, 0) : corner;
            d = spawn(BlockDisplay.class, e -> {
                e.setBlock(data);
                e.setTransformation(staged(start, new Quaternionf(), this.size, new Quaternionf()));
            });
            if (dropIn) later(() -> push(5));
        }

        void set(BlockData data) {
            d.setBlock(data);
        }

        @Override
        void shift(Vector3f by) {
            corner.add(by);
        }

        @Override
        void push(int ticks) {
            Vector3f t = corner;
            Quaternionf q = new Quaternionf();
            if (group != null) {
                t = group.apply(corner, group.angle);
                q = group.rotation(group.angle);
            }
            Session.push(d, staged(t, q, size, new Quaternionf()), ticks);
        }

        @Override
        void remove() {
            d.remove();
        }

        @Override
        void glow(Color color) {
            d.setGlowing(color != null);
            if (color != null) d.setGlowColorOverride(color);
        }
    }

    /** A machine's model: its parts, turning at a speed. */
    final class MachineThing extends Thing {
        final Machine model;
        final Vector3f cell;
        final List<DisplayPart> parts;
        final List<ItemDisplay> ds = new ArrayList<>();
        final List<Vector3f> extra = new ArrayList<>();
        final Vector3f axis;
        double angle;
        double rpm;
        private int until;
        private float drop;

        MachineThing(MachineType type, Vector3f cell, BlockFace facing, double speed,
                     java.util.function.Consumer<Machine> setup) {
            this.cell = new Vector3f(cell);
            model = type.create(manager, Pos.of(anchor.getBlock()));
            model.setFacing(facing);
            if (setup != null) setup.accept(model);
            parts = model.partsForDrawing(speed);
            axis = model.spinAxisVector();
            drop = 0.7f;
            for (DisplayPart part : parts) {
                extra.add(new Vector3f());
                ds.add(spawn(ItemDisplay.class, e -> {
                    e.setItemStack(part.displayStack());
                    e.setItemDisplayTransform(part.showsItem() ? ItemDisplay.ItemDisplayTransform.FIXED
                            : ItemDisplay.ItemDisplayTransform.NONE);
                    e.setTransformation(transformation(ds.size(), 0));
                }));
            }
            drop = 0;
            later(() -> push(5));
        }

        Transformation transformation(int i, double a) {
            Transformation t = parts.get(i).transformationAt(a, axis);
            Vector3f p = new Vector3f(cell).add(0.5f, 0.5f + drop, 0.5f).add(t.getTranslation()).add(extra.get(i));
            Quaternionf left = new Quaternionf(t.getLeftRotation());
            if (group != null) {
                p = group.apply(p, group.angle);
                left = group.rotation(group.angle).mul(left);
            }
            return staged(p, left, t.getScale(), t.getRightRotation());
        }

        @Override
        void shift(Vector3f by) {
            cell.add(by);
        }

        /** Changes the item a part shows (what a deployer holds, what lies in a depot or basin). */
        void showItem(int part, ItemStack stack) {
            if (part < ds.size()) ds.get(part).setItemStack(stack == null ? ItemStack.empty() : stack.asOne());
        }

        /** Stretches a piston's pole or a pulley's rope so its head is {@code x} blocks out. */
        void extend(double x, int ticks) {
            if (!(model instanceof dev.kinetic.machine.impl.LinearDriver d) || parts.size() < 3) return;
            d.shape(parts.get(1), parts.get(2), x);
            for (int i = 1; i <= 2; i++) Session.push(ds.get(i), transformation(i, angle), ticks);
        }

        private Vector3f armAt;
        private Vector3f armFrom;
        private Vector3f armGoal;
        private int armT;
        private int armLen;

        /** Swings a mechanical arm's claw to a point on the stage, over {@code ticks}. */
        void armTo(Vector3f point, int ticks) {
            if (!(model instanceof dev.kinetic.machine.impl.MechanicalArm)) return;
            if (armAt == null) armAt = dev.kinetic.machine.impl.MechanicalArm.restPoint();
            armFrom = new Vector3f(armAt);
            armGoal = new Vector3f(point).sub(cell).sub(0.5f, 0.5f, 0.5f);
            armT = 0;
            armLen = Math.max(2, ticks);
        }

        private void armTick() {
            if (armGoal == null || armT++ % 2 != 0) return;
            double p = Math.min(1, (armT + 1.0) / armLen);
            dev.kinetic.machine.impl.MechanicalArm.swing(parts, armFrom, armGoal, p, 2);
            for (int i = 1; i < ds.size(); i++) Session.push(ds.get(i), transformation(i, angle), 2);
            if (p >= 1) {
                armAt = armGoal;
                armGoal = null;
            }
        }

        void movePart(int part, Vector3f by, int ticks) {
            if (part >= parts.size()) return;
            extra.get(part).set(by);
            Session.push(ds.get(part), transformation(part, angle), ticks);
        }

        @Override
        void tick() {
            armTick();
            double perTick = rpm * Network.DEGREES_PER_TICK_PER_RPM;
            if (perTick == 0 || group != null && group.rpm != 0) return;
            angle = (angle + perTick) % 360000;
            if (--until > 0) return;
            int interval = (int) Math.max(1, Math.min(20, Math.floor(12 / Math.abs(perTick))));
            for (int i = 0; i < ds.size(); i++) Session.push(ds.get(i), transformation(i, angle + perTick * interval), interval);
            until = interval;
        }

        @Override
        void push(int ticks) {
            for (int i = 0; i < ds.size(); i++) Session.push(ds.get(i), transformation(i, angle), ticks);
        }

        @Override
        void remove() {
            for (ItemDisplay d : ds) d.remove();
        }

        @Override
        void glow(Color color) {
            for (ItemDisplay d : ds) {
                d.setGlowing(color != null);
                if (color != null) d.setGlowColorOverride(color);
            }
        }
    }

    /** A loose item, like one lying on the ground. */
    final class ItemThing extends Thing {
        final ItemDisplay d;
        final Vector3f at;

        private final float size;

        ItemThing(ItemStack stack, Vector3f at, float size) {
            this.size = size;
            this.at = new Vector3f(at);
            d = spawn(ItemDisplay.class, e -> {
                e.setItemStack(stack);
                e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
                e.setTransformation(transformation());
            });
        }

        Transformation transformation() {
            Vector3f p = new Vector3f(at).add(0, 0.12f, 0);
            Quaternionf q = new Quaternionf();
            if (group != null) {
                p = group.apply(p, group.angle);
                q = group.rotation(group.angle);
            }
            return staged(p, q, new Vector3f(size), new Quaternionf());
        }

        void moveTo(Vector3f to, int ticks) {
            at.set(to);
            push(ticks);
        }

        void set(ItemStack stack) {
            d.setItemStack(stack);
        }

        @Override
        void shift(Vector3f by) {
            at.add(by);
        }

        @Override
        void push(int ticks) {
            Session.push(d, transformation(), ticks);
        }

        @Override
        void remove() {
            d.remove();
        }

        @Override
        void glow(Color color) {
            d.setGlowing(color != null);
            if (color != null) d.setGlowColorOverride(color);
        }
    }

    /**
     * A caption beside the stage (on the side nearer the point it's about),
     * with a thin line to that point.
     */
    final class TextThing extends Thing {
        final TextDisplay text;
        final BlockDisplay line;

        TextThing(String s, Vector3f at) {
            // Beside the stage as the player sees it: to the left or right of its middle,
            // whichever side the point is on, a little above the point.
            Location target = world(at);
            org.bukkit.util.Vector right = new org.bukkit.util.Vector(-viewZ, 0, viewX);
            double across = target.toVector().subtract(anchor.toVector()).dot(right);
            float radius = Math.max(scene.width(), scene.depth()) * scene.scale() * 0.5f;
            double sideways = Math.signum(across == 0 ? 1 : across) * (radius + 1.1);
            Location place = anchor.clone().add(right.multiply(sideways));
            place.setY(target.getY() + 0.55);
            Vector3f top = scenePoint(place);
            text = anchor.getWorld().spawn(place, TextDisplay.class, e -> {
                e.setVisibleByDefault(false);
                e.setPersistent(false);
                e.setBillboard(Display.Billboard.CENTER);
                e.text(Component.text(s, NamedTextColor.WHITE));
                e.setLineWidth(150);
                e.setBackgroundColor(Color.fromARGB(0xD0, 0x1B, 0x1D, 0x26));
                e.setBrightness(new Display.Brightness(15, 15));
                e.setShadowed(true);
                e.setViewRange(2f);
                e.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(0.55f), new Quaternionf()));
            });
            player.showEntity(plugin, text);
            float w = 0.04f;
            Vector3f d = new Vector3f(top).sub(at);
            float length = d.length();
            Quaternionf q = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), d.normalize());
            Vector3f corner = new Vector3f(at).add(q.transform(new Vector3f(-w / 2, 0, -w / 2)));
            line = spawn(BlockDisplay.class, e -> {
                e.setBlock(Material.WHITE_CONCRETE.createBlockData());
                e.setTransformation(staged(corner, q, new Vector3f(w, length, w), new Quaternionf()));
            });
        }

        @Override
        void push(int ticks) {
        }

        @Override
        void shift(Vector3f by) {
        }

        @Override
        void remove() {
            text.remove();
            line.remove();
        }
    }

    // ------------------------------------------------------------- for scenes

    BlockThing block(String id, BlockData data, Vector3f corner, Vector3f size, boolean dropIn) {
        BlockThing t = new BlockThing(data, corner, size, dropIn);
        add(id, t);
        return t;
    }

    MachineThing machine(String id, MachineType type, Vector3f cell, BlockFace facing, double speed) {
        return machine(id, type, cell, facing, speed, null);
    }

    /** A machine set up by {@code setup} before it's drawn (a belt part, say). */
    MachineThing machine(String id, MachineType type, Vector3f cell, BlockFace facing, double speed,
                         java.util.function.Consumer<Machine> setup) {
        MachineThing t = new MachineThing(type, cell, facing, speed, setup);
        t.rpm = speed;
        add(id, t);
        return t;
    }

    ItemThing item(String id, ItemStack stack, Vector3f at) {
        return item(id, stack, at, 1.3f);
    }

    ItemThing item(String id, ItemStack stack, Vector3f at, float size) {
        ItemThing t = new ItemThing(stack, at, size);
        add(id, t);
        return t;
    }
}
