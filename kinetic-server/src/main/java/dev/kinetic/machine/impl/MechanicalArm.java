package dev.kinetic.machine.impl;

import dev.kinetic.listener.ArmListener;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Pos;
import dev.kinetic.util.Text;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Picks items up from its inputs and puts them into its outputs, one swing at
 * a time: chests and other containers, depots, basins, deployers, mills,
 * saws, item vaults and belts within five blocks. Targets are chosen by
 * right-clicking them while holding the arm, before placing it. It goes
 * round its inputs and outputs in turn, and only picks up what one of its
 * outputs will take. Powered from below; swings faster the faster it turns.
 */
public class MechanicalArm extends Machine {
    public static final double RANGE = 5.0;
    public static final int MAX_TARGETS = 16;

    // Geometry, in blocks from the middle of its block.
    static final float SHOULDER_Y = 3 / 16f;
    static final float LOWER = 18 / 16f;
    static final float UPPER = 18 / 16f;
    /** How far the two arm pieces may telescope out to reach a far target. */
    static final float MAX_STRETCH = 2.4f;
    static final float CLAW = 7 / 16f;
    static final float HOLD = 5 / 16f;
    private static final int IDLE_WAIT = 5;

    private static final NamespacedKey TARGETS = new NamespacedKey("kinetic", "arm_targets");
    private static final NamespacedKey HELD = new NamespacedKey("kinetic", "held");
    private static final NamespacedKey NEXT = new NamespacedKey("kinetic", "arm_next");

    /** A block it works with: an input (takes from it) or an output (puts into it). */
    public record Target(int x, int y, int z, boolean input) {
        public Block block(World w) {
            return w.getBlockAt(x, y, z);
        }

        public boolean same(Block b) {
            return b.getX() == x && b.getY() == y && b.getZ() == z;
        }

        String line() {
            return x + "," + y + "," + z + "," + (input ? "in" : "out");
        }

        static Target parse(String s) {
            String[] p = s.split(",");
            return new Target(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), p[3].equals("in"));
        }
    }

    /** Where the claw is aimed: a turn about the arm, a distance out and a height (from the block's middle). */
    record Aim(double yaw, double reach, double height) {
        Vector3f point() {
            return new Vector3f((float) (Math.sin(yaw) * reach), (float) height, (float) (Math.cos(yaw) * reach));
        }
    }

    private final List<Target> targets = new ArrayList<>();
    private ItemStack held;
    private int nextIn;
    private int nextOut;
    private int wait = IDLE_WAIT;
    /** Ticks to hold still at a target before swinging off, so the hand-over reads. */
    private int dwell;
    private int backoff = IDLE_WAIT;

    // The swing in progress (goal is null while it waits).
    private Target goal;
    private Target planned;
    private ItemStack fetching;
    private double progress;
    private Aim from;
    private Aim at;
    private int sinceVisual;

    public MechanicalArm(MachineManager manager, Pos pos) {
        super(manager, MachineType.MECHANICAL_ARM, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return face == BlockFace.DOWN;
    }

    @Override
    public double impactPerRpm() {
        return 2;
    }

    // -------------------------------------------------------------- targets

    public List<Target> targets() {
        return List.copyOf(targets);
    }

    public void setTargets(List<Target> list) {
        targets.clear();
        for (Target t : list) if (targets.size() < MAX_TARGETS) targets.add(t);
        nextIn = 0;
        nextOut = 0;
        if (goal != null && !targets.contains(goal)) goal = null;
        wait = 1;
        backoff = IDLE_WAIT;
        manager.markChunkDirty(pos);
    }

    /** Whether a block is close enough for this arm to work with. */
    public boolean inRange(Block b) {
        return b.getWorld().equals(world()) && b.getLocation().add(0.5, 0.5, 0.5).distance(center()) <= RANGE + 0.01;
    }

    public int count(boolean input) {
        int n = 0;
        for (Target t : targets) if (t.input == input) n++;
        return n;
    }

    private boolean loaded(Target t) {
        return world().isChunkLoaded(t.x >> 4, t.z >> 4);
    }

    private boolean usable(Target t) {
        if (!loaded(t)) return false;
        Block b = t.block(world());
        return t.input ? ArmTargets.canTakeFrom(manager, b) : ArmTargets.canPutInto(manager, b);
    }

    // ----------------------------------------------------------------- work

    /** Ticks for one swing at this speed: 30 at 16 RPM, 15 at 32 RPM, never under 3. */
    private static double swingTicks(double rpm) {
        return Math.max(3, Math.min(60, 480 / Math.max(1e-6, Math.abs(rpm))));
    }

    private static int dwellTicks(double rpm) {
        return (int) Math.max(2, Math.min(10, swingTicks(rpm) / 3));
    }

    @Override
    public void tick(long tick) {
        if (speed == 0) return;
        if (goal != null) {
            if (dwell > 0) {
                dwell--;
                return;
            }
            double step = 1 / swingTicks(speed);
            progress = Math.min(1, progress + step);
            at = blend(from, aimAt(goal), progress);
            if (++sinceVisual >= 2 || progress >= 1) {
                // Send where it will be two ticks from now, for the client to move towards.
                Aim ahead = blend(from, aimAt(goal), Math.min(1, progress + step * 2));
                pose(progress >= 1 ? at : ahead, 2);
                sinceVisual = 0;
            }
            if (progress >= 1) arrive();
            return;
        }
        if (--wait > 0) return;
        if (!findWork()) {
            wait = backoff;
            backoff = Math.min(backoff * 2, 40);
        }
    }

    private boolean findWork() {
        if (held != null) {
            Target out = findOutput(held, null, true);
            if (out == null) return false;
            swingTo(out);
            return true;
        }
        List<Target> ins = new ArrayList<>();
        for (Target t : targets) if (t.input) ins.add(t);
        for (int k = 0; k < ins.size(); k++) {
            int i = (nextIn + k) % ins.size();
            Target in = ins.get(i);
            if (!usable(in)) continue;
            ItemStack sample = ArmTargets.peek(manager, in.block(world()), s -> findOutput(s, in, false) != null);
            if (sample == null) continue;
            planned = findOutput(sample, in, true);
            fetching = sample;
            nextIn = i + 1;
            swingTo(in);
            return true;
        }
        return false;
    }

    /** The next output (taking turns) that has room for some of {@code stack}; advances the turn if {@code take}. */
    private Target findOutput(ItemStack stack, Target except, boolean take) {
        List<Target> outs = new ArrayList<>();
        for (Target t : targets) if (!t.input) outs.add(t);
        for (int k = 0; k < outs.size(); k++) {
            int i = (nextOut + k) % outs.size();
            Target t = outs.get(i);
            if (except != null && t.x == except.x && t.y == except.y && t.z == except.z) continue;
            if (!usable(t) || ArmTargets.room(manager, t.block(world()), stack.asOne()) <= 0) continue;
            if (take) nextOut = i + 1;
            return t;
        }
        return null;
    }

    private void swingTo(Target t) {
        goal = t;
        progress = 0;
        from = at != null ? at : rest(0);
        sinceVisual = 2;
        backoff = IDLE_WAIT;
    }

    private void arrive() {
        Target t = goal;
        goal = null;
        progress = 0;
        wait = 1;
        if (t.input) {
            if (fetching == null || !usable(t)) return;
            ItemStack full = fetching.asQuantity(fetching.getMaxStackSize());
            if (planned == null || !usable(planned) || ArmTargets.room(manager, planned.block(world()), full) <= 0) {
                planned = findOutput(fetching, t, true);
                if (planned == null) return;
            }
            int room = ArmTargets.room(manager, planned.block(world()), full);
            ItemStack got = ArmTargets.take(manager, t.block(world()), fetching, Math.min(room, fetching.getMaxStackSize()));
            fetching = null;
            if (got == null) return;
            held = got;
            showHeld();
            world().playSound(center(), Sound.ENTITY_ITEM_PICKUP, 0.3f, 1.6f);
            manager.markChunkDirty(pos);
            swingTo(planned);
            dwell = dwellTicks(speed);
            return;
        }
        if (held == null) return;
        held = usable(t) ? ArmTargets.put(manager, t.block(world()), held) : held;
        wait = held != null ? IDLE_WAIT : dwellTicks(speed); // with leftovers, look for somewhere else
        showHeld();
        world().playSound(center(), Sound.ENTITY_ITEM_FRAME_ADD_ITEM, 0.4f, 1.3f);
        manager.markChunkDirty(pos);
    }

    private void showHeld() {
        if (parts.size() > 5) parts.get(5).setItem(held);
    }

    // ------------------------------------------------------------- aiming

    private Aim aimAt(Target t) {
        // Never load a chunk just to aim: an unloaded target is aimed at its top middle.
        Vector point = loaded(t) ? ArmTargets.grabPoint(t.block(world())) : new Vector(t.x + 0.5, t.y + 1, t.z + 0.5);
        Vector g = point.subtract(center().toVector());
        double reach = Math.hypot(g.getX(), g.getZ());
        double yaw = reach > 0.05 ? Math.atan2(g.getX(), g.getZ()) : at != null ? at.yaw : 0;
        return new Aim(yaw, reach, g.getY());
    }

    /** Resting: claw raised in front of it. */
    private static Aim rest(double yaw) {
        return new Aim(yaw, 1.3, SHOULDER_Y + 0.6);
    }

    /** Partway from {@code a} to {@code b}, easing in and out, lifting over the middle, turning the short way. */
    private static Aim blend(Aim a, Aim b, double p) {
        double e = p * p * (3 - 2 * p);
        double turn = Math.IEEEremainder(b.yaw - a.yaw, Math.PI * 2);
        double lift = 0.35 * Math.sin(Math.PI * e);
        return new Aim(a.yaw + turn * e, a.reach + (b.reach - a.reach) * e, a.height + (b.height - a.height) * e + lift);
    }

    private void pose(Aim a, int ticks) {
        solve(parts, a.yaw, a.point(), ticks);
    }

    /**
     * Puts an arm's parts (base, swivel, lower arm, upper arm, claw, held
     * item) in place for its claw to reach {@code grab}, relative to the
     * middle of its block, coming at it from above where it can. Out of
     * reach, the arm stretches towards it. Also used by ponder scenes.
     */
    public static void solve(List<DisplayPart> parts, double yaw, Vector3f grab, int ticks) {
        if (parts.size() < 6) return;
        Vector3f s = new Vector3f(0, SHOULDER_Y, 0);
        Vector3f fwd = new Vector3f((float) Math.sin(yaw), 0, (float) Math.cos(yaw));
        Vector3f approach = new Vector3f(s).sub(grab).mul(0.4f).add(0, 1, 0).normalize();
        Vector3f wristGoal = new Vector3f(approach).mul(CLAW).add(grab);
        Vector3f rel = new Vector3f(wristGoal).sub(s);
        double f = rel.x * fwd.x + rel.z * fwd.z;
        double up = rel.y;
        double d = Math.hypot(f, up);
        // Out of reach, the arm straightens and its pieces telescope out (up to a limit).
        double max = LOWER + UPPER - 0.002;
        double stretch = 1;
        if (d > max) {
            double reach = Math.min(d, max * MAX_STRETCH);
            f *= reach / d;
            up *= reach / d;
            d = reach;
            stretch = d / max;
        }
        float lower = (float) (LOWER * stretch), upper = (float) (UPPER * stretch);
        if (d < 0.1) {
            f = 0;
            up = 0.1;
            d = 0.1;
        }
        double alpha = Math.atan2(f, up);
        double cosB = (lower * lower + d * d - upper * upper) / (2 * lower * d);
        double phi1 = alpha - Math.acos(Math.max(-1, Math.min(1, cosB)));
        double ef = lower * Math.sin(phi1), eu = lower * Math.cos(phi1);
        double phi2 = Math.atan2(f - ef, up - eu);
        Quaternionf q1 = joint(yaw, phi1), q2 = joint(yaw, phi2);
        Vector3f elbow = q1.transform(new Vector3f(0, lower, 0)).add(s);
        Vector3f wrist = q2.transform(new Vector3f(0, upper, 0)).add(elbow);
        Vector3f toGrab = new Vector3f(grab).sub(wrist);
        double phi3 = Math.atan2(toGrab.x * fwd.x + toGrab.z * fwd.z, toGrab.y);
        Quaternionf q3 = joint(yaw, phi3);
        parts.get(1).moveTo(new Vector3f(), new Quaternionf().rotationY((float) yaw), ticks);
        parts.get(2).scale(1, (float) stretch, 1).moveTo(s, q1, ticks);
        parts.get(3).scale(1, (float) stretch, 1).moveTo(elbow, q2, ticks);
        parts.get(4).moveTo(wrist, q3, ticks);
        parts.get(5).moveTo(q3.transform(new Vector3f(0, HOLD, 0)).add(wrist), q3, ticks);
    }

    /**
     * Poses an arm part of the way ({@code p}, 0 to 1) through a swing between
     * two claw points, relative to the middle of its block. Used by ponder scenes.
     */
    public static void swing(List<DisplayPart> parts, Vector3f from, Vector3f to, double p, int ticks) {
        Aim a = blend(aimOf(from, 0), aimOf(to, aimOf(from, 0).yaw), p);
        solve(parts, a.yaw, a.point(), ticks);
    }

    /** Where a resting arm's claw is, relative to the middle of its block. */
    public static Vector3f restPoint() {
        return rest(0).point();
    }

    private static Aim aimOf(Vector3f g, double fallbackYaw) {
        double reach = Math.hypot(g.x, g.z);
        return new Aim(reach > 0.05 ? Math.atan2(g.x, g.z) : fallbackYaw, reach, g.y);
    }

    /** Turned {@code yaw} about the arm, then tipped {@code pitch} forward from straight up. */
    private static Quaternionf joint(double yaw, double pitch) {
        return new Quaternionf().rotationY((float) yaw).rotateX((float) pitch);
    }

    // -------------------------------------------------------------- visuals

    @Override
    protected void createParts() {
        if (at == null) at = rest(0);
        parts.add(new DisplayPart("mechanical_arm_base", new Quaternionf(), false));
        for (String p : List.of("swivel", "lower", "upper", "head")) {
            parts.add(new DisplayPart("mechanical_arm_" + p, new Quaternionf(), false));
        }
        parts.add(DisplayPart.item(held, new Quaternionf()).scale(0.35f));
        solve(parts, at.yaw, at.point(), 0);
    }

    /** Points the arm at its first target once it has some (instead of straight ahead). */
    private void faceFirstTarget() {
        if (targets.isEmpty() || goal != null) return;
        Aim a = aimAt(targets.getFirst());
        at = rest(a.yaw);
        pose(at, 10);
    }

    // ---------------------------------------------------------------- hands

    @Override
    public boolean onUse(Player player, ItemStack hand, boolean sneaking) {
        if (!hand.isEmpty()) return false;
        ArmListener.flash(player, this);
        return true;
    }

    @Override
    public void onPlacedBy(Player player) {
        ArmListener.bind(player, this);
        faceFirstTarget();
    }

    /** Called by the listener after its targets were edited. */
    public void edited() {
        faceFirstTarget();
    }

    @Override
    public void onRemoved() {
        if (held != null) dev.kinetic.util.ItemMoves.drop(center(), held);
        held = null;
    }

    // ---------------------------------------------------------- persistence

    @Override
    public void save(PersistentDataContainer data) {
        List<String> lines = new ArrayList<>();
        for (Target t : targets) lines.add(t.line());
        data.set(TARGETS, PersistentDataType.LIST.strings(), lines);
        if (held != null) data.set(HELD, PersistentDataType.BYTE_ARRAY, held.serializeAsBytes());
        data.set(NEXT, PersistentDataType.INTEGER_ARRAY, new int[]{nextIn, nextOut});
    }

    @Override
    public void load(PersistentDataContainer data) {
        targets.clear();
        for (String s : data.getOrDefault(TARGETS, PersistentDataType.LIST.strings(), List.of())) {
            try {
                targets.add(Target.parse(s));
            } catch (RuntimeException ignored) {
                // a damaged entry: skip it
            }
        }
        byte[] bytes = data.get(HELD, PersistentDataType.BYTE_ARRAY);
        held = bytes == null ? null : ItemStack.deserializeBytes(bytes);
        int[] next = data.get(NEXT, PersistentDataType.INTEGER_ARRAY);
        if (next != null && next.length == 2) {
            nextIn = next[0];
            nextOut = next[1];
        }
        if (!targets.isEmpty()) at = rest(aimAt(targets.getFirst()).yaw);
    }

    @Override
    public String detail() {
        if (targets.isEmpty()) return "No targets: hold an arm and right-click blocks to link them";
        String io = count(true) + " in, " + count(false) + " out. ";
        if (held != null) return io + "Carrying " + held.getAmount() + "x " + Text.itemName(held);
        if (speed == 0) return io + "Needs rotation from below";
        return io + (goal != null && fetching != null ? "Fetching " + Text.itemName(fetching) : "Waiting for something to move");
    }
}
