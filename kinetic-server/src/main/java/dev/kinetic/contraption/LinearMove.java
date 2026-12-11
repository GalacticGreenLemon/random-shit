package dev.kinetic.contraption;

import dev.kinetic.machine.MachineManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.joml.Vector3f;
import org.joml.Vector3i;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A build sliding in a straight line: pushed by a mechanical piston, hung from
 * a rope pulley or carried along a gantry. At each whole block, drills and
 * saws on it clear the way, then it checks that every spot one block on is
 * free before going on. Whatever stands on top rides along. When it stops,
 * the blocks go back into the world ({@link #land()}).
 * <p>
 * Its displays are only sent where it's going when that changes (a new block
 * ahead turned out free, or the speed changed): the client slides them there
 * in a straight line, so a steady move costs a packet per block or two.
 */
public final class LinearMove {
    /** The driver's own rule on how far it may go (a piston's poles, a gantry's shafts). */
    @FunctionalInterface
    public interface Limit {
        boolean allows(int whole);
    }

    /** Told where the build is being drawn to (the driver moves its head or rope along). */
    @FunctionalInterface
    public interface Follower {
        void slideTo(double at, int ticks);
    }

    /** Marks a player whose gravity a ride turned off, so a crash or quit can't leave them floating. */
    public static final String RIDING_TAG = "kinetic_riding";
    /** Fastest a build moves, in blocks per tick. */
    public static final double MAX_SPEED = 0.49;
    private static final double EPS = 1e-6;
    private static final Map<ChunkKey, Integer> TICKETS = new HashMap<>();

    private record ChunkKey(UUID world, int x, int z) {
    }

    private final MachineManager manager;
    /** Null when nothing is attached (a piston's bare pole still moves). */
    private final Contraption build;
    private final Block anchor;
    private final BlockFace dir;
    private final UUID owner;
    private double at;
    private boolean held;
    private double sentTo = Double.NaN;
    private double sentSpeed;
    private int lookFrom = Integer.MIN_VALUE;
    private boolean lookFree;
    private Follower follower;
    private final Set<UUID> riders = new HashSet<>();
    private final Set<ChunkKey> tickets = new HashSet<>();
    private final List<Vector3i> cells;
    private final Set<Vector3i> cellSet;
    private final int minX, minY, minZ, maxX, maxY, maxZ;

    /**
     * {@code anchor} is the block the build's offsets count from; {@code dir}
     * the way positive moves go; {@code at} how far it has already moved (a
     * move picked up again after a restart).
     */
    public LinearMove(MachineManager manager, Contraption build, Block anchor, BlockFace dir, UUID owner, double at) {
        this.manager = manager;
        this.build = build;
        this.anchor = anchor;
        this.dir = dir;
        this.owner = owner;
        this.at = at;
        this.cells = build == null ? List.of() : build.cells();
        this.cellSet = new HashSet<>(cells);
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (Vector3i c : cells) {
            x0 = Math.min(x0, c.x);
            y0 = Math.min(y0, c.y);
            z0 = Math.min(z0, c.z);
            x1 = Math.max(x1, c.x);
            y1 = Math.max(y1, c.y);
            z1 = Math.max(z1, c.z);
        }
        minX = x0;
        minY = y0;
        minZ = z0;
        maxX = x1;
        maxY = y1;
        maxZ = z1;
    }

    public Contraption build() {
        return build;
    }

    public Block anchor() {
        return anchor;
    }

    public BlockFace dir() {
        return dir;
    }

    public UUID owner() {
        return owner;
    }

    /** How far it has moved from where it was assembled, in blocks along {@link #dir()}. */
    public double at() {
        return at;
    }

    /** Whether a drill or saw on it is breaking a block (it waits for it). */
    public boolean held() {
        return held;
    }

    public void setFollower(Follower follower) {
        this.follower = follower;
    }

    /** Converts a linear speed from an RPM: Create-style, 1/512 of a block per tick per RPM. */
    public static double speedOf(double rpm) {
        return Math.max(-MAX_SPEED, Math.min(MAX_SPEED, rpm / 512.0));
    }

    private Vector3f shift(double d) {
        return new Vector3f((float) (dir.getModX() * d), (float) (dir.getModY() * d), (float) (dir.getModZ() * d));
    }

    private Vector3i offset(int whole) {
        return new Vector3i(dir.getModX() * whole, dir.getModY() * whole, dir.getModZ() * whole);
    }

    /**
     * Whether a build with blocks at {@code footprint} (offsets from
     * {@code anchor}, still standing in the world) could move {@code d}:
     * every spot it would take is free or one of its own.
     */
    public static boolean canShift(World world, Block anchor, List<Vector3i> footprint, Vector3i d) {
        Set<Vector3i> own = new HashSet<>(footprint);
        for (Vector3i c : footprint) {
            Vector3i to = new Vector3i(c).add(d);
            if (own.contains(to)) continue;
            if (!Contraption.free(world, anchor.getX() + to.x, anchor.getY() + to.y, anchor.getZ() + to.z)) return false;
        }
        return true;
    }

    private boolean canEnter(int whole, Limit limit) {
        if (!limit.allows(whole)) return false;
        if (build == null) return true;
        Vector3i d = offset(whole);
        if (!Contraption.fits(anchor.getWorld(), anchor.getX() + d.x, anchor.getY() + d.y, anchor.getZ() + d.z, cells)) return false;
        ticket(whole);
        return true;
    }

    // ------------------------------------------------------------------ moving

    /**
     * Moves one tick at {@code v} blocks per tick (signed). Returns false when
     * it can't go on that way (blocked, or the driver's limit): it is then
     * standing at a whole block, ready to {@link #land()}.
     */
    public boolean tick(double v, Limit limit, long tick) {
        if (v == 0) return false;
        int sign = v > 0 ? 1 : -1;
        double left = Math.abs(v);
        double before = at;
        boolean blocked = false;
        boolean worked = false;
        held = false;
        while (true) {
            if (Math.abs(at - Math.rint(at)) < EPS) {
                int k = (int) Math.rint(at);
                at = k;
                if (!worked && build != null && build.hasTools()) {
                    worked = true;
                    held = workTools(k, tick);
                    if (held) break;
                }
                if (!canEnter(k + sign, limit)) {
                    blocked = true;
                    break;
                }
            }
            if (left <= EPS) break;
            double next = sign > 0 ? Math.floor(at + EPS) + 1 : Math.ceil(at - EPS) - 1;
            double dist = Math.abs(next - at);
            if (left >= dist - EPS) {
                at = next;
                left -= dist;
            } else {
                at += sign * left;
                left = 0;
            }
        }
        carryRiders(at - before);
        sendVisuals(v, sign, limit, blocked);
        tickTools(v);
        return !blocked;
    }

    private boolean workTools(int k, long tick) {
        Player who = owner == null ? null : Bukkit.getPlayer(owner);
        Location centre = anchor.getLocation().add(0.5, 0.5, 0.5);
        Vector3f s = shift(k);
        return build.workTools(manager, centre.add(s.x, s.y, s.z), 0, who, owner == null, true, tick);
    }

    private void sendVisuals(double v, int sign, Limit limit, boolean blocked) {
        double target;
        if (held || blocked) {
            target = at;
        } else {
            // The next whole block ahead has been checked; look one further for a smooth run.
            int next = (int) (sign > 0 ? Math.floor(at + EPS) + 1 : Math.ceil(at - EPS) - 1);
            target = next;
            boolean tools = build != null && build.hasTools();
            if (!tools && Math.abs(at - Math.rint(at)) >= EPS) {
                // Mid-block: the block it's heading into is known free; peek past it.
                if (lookFrom != next) {
                    lookFrom = next;
                    lookFree = canEnter(next + sign, limit);
                }
                if (lookFree) target = next + sign;
            } else if (!tools) {
                // Standing on a whole block (just checked the next one): peek one more.
                int k = (int) Math.rint(at);
                if (lookFrom != k + sign) {
                    lookFrom = k + sign;
                    lookFree = canEnter(k + 2 * sign, limit);
                }
                if (lookFree) target = k + 2 * sign;
            }
        }
        if (target == sentTo && v == sentSpeed) return;
        int ticks = target == at ? 1 : (int) Math.max(1, Math.ceil(Math.abs(target - at) / Math.abs(v)));
        sentTo = target;
        sentSpeed = v;
        send(target, ticks);
    }

    private void send(double target, int ticks) {
        if (build != null) {
            Vector3f s = shift(target);
            build.slideBlocks(s, ticks);
            CarriedMachine.Frame frame = build.frameAt(s);
            for (CarriedMachine m : build.machines()) if (m.rpm == 0) m.push(frame, m.angle, ticks);
        }
        if (follower != null) follower.slideTo(target, ticks);
    }

    /** Drill heads and saw blades turn every tick, moved along with the build. */
    private void tickTools(double v) {
        if (build == null) return;
        double nextAt = held ? at : at + v;
        if (!Double.isNaN(sentTo)) {
            nextAt = v > 0 ? Math.min(nextAt, Math.max(at, sentTo)) : Math.max(nextAt, Math.min(at, sentTo));
        }
        CarriedMachine.Frame frame = build.frameAt(shift(nextAt));
        for (CarriedMachine m : build.machines()) {
            if (m.rpm == 0) continue;
            m.advance();
            m.push(frame, m.angle + m.rpm * dev.kinetic.machine.Network.DEGREES_PER_TICK_PER_RPM, 1);
        }
    }

    /** Draws the build where it is now (spawned again after a restart, say). */
    public void spawn() {
        sentTo = Double.NaN;
        ticket((int) Math.rint(at));
        if (build == null) return;
        build.setPivot(new Vector3f(0.5f), shift(at));
        build.spawn(manager, anchor.getLocation().add(0.5, 0.5, 0.5), 0);
    }

    public void despawn() {
        if (build != null) build.despawn();
    }

    public boolean visualsValid() {
        return build == null || build.visualsValid();
    }

    /**
     * Puts the blocks back at the nearest whole block (it checked that spot
     * before moving into it), lets riders go and releases its chunks.
     * Returns how many whole blocks it ended up from where it started.
     */
    public int land() {
        int k = (int) Math.rint(at);
        at = k;
        settleRiders();
        releaseRiders();
        if (build != null) build.disassemble(manager, anchor.getRelative(dir, k), 0, owner);
        releaseTickets();
        return k;
    }

    // ------------------------------------------------------------------ riders

    /** Moves whatever stands on top of the build along with it. */
    private void carryRiders(double moved) {
        if (build == null) return;
        Set<UUID> now = new HashSet<>();
        if (moved != 0 || !riders.isEmpty()) {
            World w = anchor.getWorld();
            Vector3f s = shift(at - moved); // where the build was when they stood on it
            double ox = anchor.getX() + s.x, oy = anchor.getY() + s.y, oz = anchor.getZ() + s.z;
            BoundingBox box = new BoundingBox(ox + minX - 0.5, oy + minY, oz + minZ - 0.5,
                    ox + maxX + 1.5, oy + maxY + 2.6, oz + maxZ + 1.5);
            Vector delta = new Vector(dir.getModX() * moved, dir.getModY() * moved, dir.getModZ() * moved);
            for (Entity e : w.getNearbyEntities(box)) {
                if (!(e instanceof LivingEntity || e instanceof Item) || e instanceof Display) continue;
                if (e.isInsideVehicle() || e instanceof Player p && (p.isFlying() || p.getGameMode() == org.bukkit.GameMode.SPECTATOR)) continue;
                Location l = e.getLocation();
                double lx = l.getX() - ox, ly = l.getY() - oy, lz = l.getZ() - oz;
                int cx = (int) Math.floor(lx), cz = (int) Math.floor(lz);
                int cy = (int) Math.floor(ly - 0.5);
                if (!cellSet.contains(new Vector3i(cx, cy, cz)) || cellSet.contains(new Vector3i(cx, cy + 1, cz))) continue;
                double above = ly - (cy + 1);
                if (above < -0.45 || above > 0.6) continue;
                now.add(e.getUniqueId());
                double floorY = oy + delta.getY() + cy + 1;
                ride(e, delta, floorY);
            }
        }
        for (UUID id : riders) {
            if (now.contains(id)) continue;
            Entity e = Bukkit.getEntity(id);
            if (e != null) letGo(e);
        }
        riders.clear();
        riders.addAll(now);
    }

    private void ride(Entity e, Vector delta, double floorY) {
        e.setFallDistance(0);
        Location l = e.getLocation();
        if (e instanceof Player p) {
            // The client moves the player itself: keep it from falling through the
            // (collision-less) displays, and give it the build's speed.
            if (p.hasGravity()) {
                p.setGravity(false);
                p.addScoreboardTag(RIDING_TAG);
            }
            double drift = l.getY() + delta.getY() - floorY;
            if (Math.abs(drift) > 0.35) {
                Location fix = l.clone().add(delta);
                fix.setY(floorY);
                p.teleport(fix);
            }
            p.setVelocity(delta);
            return;
        }
        Location to = l.clone().add(delta);
        if (Math.abs(to.getY() - floorY) < 0.6) to.setY(floorY);
        e.teleport(to);
        e.setVelocity(new Vector(0, 0, 0));
    }

    /** Gives a rider its gravity back. */
    public static void letGo(Entity e) {
        if (e instanceof Player p && p.getScoreboardTags().contains(RIDING_TAG)) {
            p.removeScoreboardTag(RIDING_TAG);
            p.setGravity(true);
            p.setFallDistance(0);
        }
    }

    /**
     * Lifts riders onto the top of the block they stand on before the blocks
     * go back: a player even a little inside one would be pushed off sideways.
     */
    private void settleRiders() {
        if (build == null || riders.isEmpty()) return;
        Vector3f s = shift(at);
        double ox = anchor.getX() + s.x, oy = anchor.getY() + s.y, oz = anchor.getZ() + s.z;
        for (UUID id : riders) {
            Entity e = Bukkit.getEntity(id);
            if (e == null) continue;
            Location l = e.getLocation();
            int cx = (int) Math.floor(l.getX() - ox), cz = (int) Math.floor(l.getZ() - oz);
            int cy = (int) Math.floor(l.getY() - oy - 0.5);
            if (!cellSet.contains(new Vector3i(cx, cy, cz))) continue;
            double top = oy + cy + 1;
            if (l.getY() < top + 0.02) {
                Location fix = l.clone();
                fix.setY(top + 0.02);
                e.teleport(fix);
            }
            e.setVelocity(new Vector(0, 0, 0));
        }
    }

    private void releaseRiders() {
        for (UUID id : riders) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) letGo(e);
        }
        riders.clear();
    }

    // ----------------------------------------------------------------- chunks

    /** Keeps the chunks the build covers at {@code whole} loaded while it moves. */
    private void ticket(int whole) {
        World w = anchor.getWorld();
        Plugin plugin = manager.plugin();
        Vector3i d = offset(whole);
        Set<ChunkKey> want = new HashSet<>();
        want.add(new ChunkKey(w.getUID(), anchor.getX() >> 4, anchor.getZ() >> 4));
        if (build != null) {
            want.add(new ChunkKey(w.getUID(), (anchor.getX() + d.x + minX) >> 4, (anchor.getZ() + d.z + minZ) >> 4));
            want.add(new ChunkKey(w.getUID(), (anchor.getX() + d.x + maxX) >> 4, (anchor.getZ() + d.z + maxZ) >> 4));
            want.add(new ChunkKey(w.getUID(), (anchor.getX() + d.x + minX) >> 4, (anchor.getZ() + d.z + maxZ) >> 4));
            want.add(new ChunkKey(w.getUID(), (anchor.getX() + d.x + maxX) >> 4, (anchor.getZ() + d.z + minZ) >> 4));
        }
        for (ChunkKey k : want) {
            if (!tickets.add(k)) continue;
            if (TICKETS.merge(k, 1, Integer::sum) == 1) w.addPluginChunkTicket(k.x(), k.z(), plugin);
        }
    }

    private void releaseTickets() {
        Plugin plugin = manager.plugin();
        for (ChunkKey k : tickets) {
            int n = TICKETS.merge(k, -1, Integer::sum);
            if (n > 0) continue;
            TICKETS.remove(k);
            World w = Bukkit.getWorld(k.world());
            if (w != null && plugin.isEnabled()) w.removePluginChunkTicket(k.x(), k.z(), plugin);
        }
        tickets.clear();
    }
}
