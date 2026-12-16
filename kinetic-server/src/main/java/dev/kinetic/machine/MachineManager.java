package dev.kinetic.machine;

import dev.kinetic.KineticPlugin;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Owns every loaded machine: registry, persistence (in chunk data), the
 * kinetic solver that works out speeds and stress, and the per-tick update.
 */
public final class MachineManager {
    public static final String PART_TAG = "kinetic_part";
    public static final double MAX_RPM = 256;

    private final KineticPlugin plugin;
    private final NamespacedKey machinesKey;
    private final NamespacedKey kType;
    private final NamespacedKey kX;
    private final NamespacedKey kY;
    private final NamespacedKey kZ;
    private final NamespacedKey kAxis;
    private final NamespacedKey kFacing;
    private final NamespacedKey kData;

    private final Map<Pos, Machine> machines = new HashMap<>();
    private final Map<Pos.ChunkPos, Set<Machine>> byChunk = new HashMap<>();
    private final Set<Machine> dirty = new LinkedHashSet<>();
    private final Set<Network> networks = new HashSet<>();
    private final Set<Pos.ChunkPos> dirtyChunks = new HashSet<>();
    private final Set<UUID> held = new HashSet<>();
    private long tick;
    private boolean warnedTickError;
    private boolean syntheticBreak;

    public MachineManager(KineticPlugin plugin) {
        this.plugin = plugin;
        this.machinesKey = new NamespacedKey(plugin, "machines");
        this.kType = new NamespacedKey(plugin, "type");
        this.kX = new NamespacedKey(plugin, "x");
        this.kY = new NamespacedKey(plugin, "y");
        this.kZ = new NamespacedKey(plugin, "z");
        this.kAxis = new NamespacedKey(plugin, "axis");
        this.kFacing = new NamespacedKey(plugin, "facing");
        this.kData = new NamespacedKey(plugin, "data");
    }

    public KineticPlugin plugin() {
        return plugin;
    }

    // ------------------------------------------------------------------ lookup

    public Machine at(Pos pos) {
        return machines.get(pos);
    }

    public Machine at(Block block) {
        if (!MachineType.Shape.isMachineBlock(block.getType())) return null;
        return machines.get(Pos.of(block));
    }

    public Collection<Machine> all() {
        return Collections.unmodifiableCollection(machines.values());
    }

    public int networkCount() {
        return networks.size();
    }

    // ----------------------------------------------------- held items (press)

    /** Something moving on its own outside any machine (a gantry carriage on its way). */
    public interface Mover {
        /** One tick; returns false once it's done (and has put itself back). */
        boolean tick(long tick);

        /** Stops now and puts everything back. */
        void land();
    }

    private final List<Mover> movers = new ArrayList<>();

    public void addMover(Mover m) {
        movers.add(m);
    }

    public int moverCount() {
        return movers.size();
    }

    public void hold(Entity e) {
        held.add(e.getUniqueId());
    }

    public void release(Entity e) {
        held.remove(e.getUniqueId());
    }

    public boolean isHeld(Entity e) {
        return held.contains(e.getUniqueId());
    }

    // --------------------------------------------------------- protection

    /**
     * Asks protection plugins whether {@code player} may break the machine at
     * {@code block}, by firing a block break event they can cancel.
     */
    public BlockBreakEvent checkBreak(Block block, Player player) {
        BlockBreakEvent event = new BlockBreakEvent(block, player);
        syntheticBreak = true;
        try {
            Bukkit.getPluginManager().callEvent(event);
        } finally {
            syntheticBreak = false;
        }
        return event;
    }

    public boolean isSyntheticBreak() {
        return syntheticBreak;
    }

    // ---------------------------------------------------------- add / remove

    /** Registers a machine and draws it. The block must already be its collision block. */
    public void add(Machine m) {
        machines.put(m.pos, m);
        byChunk.computeIfAbsent(m.pos.chunk(), k -> new HashSet<>()).add(m);
        m.registered = true;
        m.spawnVisuals();
        markAround(m.pos);
        markChunkDirty(m.pos);
        neighborsChanged(m.pos);
    }

    private void neighborsChanged(Pos p) {
        for (BlockFace f : Orient.SIX) {
            Machine n = machines.get(p.rel(f));
            if (n != null) n.onNeighborChanged();
        }
    }

    /** Forgets a machine and removes its visuals. Does not touch the block. */
    public void remove(Machine m) {
        if (!m.registered) return;
        markAround(m.pos);
        m.registered = false;
        machines.remove(m.pos);
        Set<Machine> set = byChunk.get(m.pos.chunk());
        if (set != null) {
            set.remove(m);
            if (set.isEmpty()) byChunk.remove(m.pos.chunk());
        }
        dirty.remove(m);
        m.despawnVisuals();
        m.network = null;
        m.onUnregistered();
        neighborsChanged(m.pos);
    }

    /** Places a new machine at {@code block}, oriented from how the player clicked. */
    public Machine place(MachineType type, Block block, BlockFace clicked, Player player) {
        return place(type, block, clicked, player, null, null);
    }

    /**
     * Like {@link #place(MachineType, Block, BlockFace, Player)}, with the item
     * placed (sails keep their colour) and an optional orientation override
     * (placement helpers, contraptions putting blocks back).
     */
    public Machine place(MachineType type, Block block, BlockFace clicked, Player player, ItemStack item,
                         java.util.function.Consumer<Machine> orient) {
        Machine m = type.create(this, Pos.of(block));
        BlockFace look = player != null ? player.getFacing() : BlockFace.NORTH;
        switch (type.orient()) {
            case AXIS -> m.setAxis(Orient.axisOf(clicked));
            case AXIS_HORIZONTAL -> m.setAxis(Orient.axisOf(clicked) != Axis.Y
                    ? Orient.axisOf(clicked)
                    : Orient.horizontalPerpendicular(Orient.axisOf(look)));
            case AXIS_Y -> m.setAxis(Axis.Y);
            case FACING -> m.setFacing(clicked);
            case FACING_INTO -> m.setFacing(clicked.getOppositeFace());
            case FACING_HORIZONTAL -> m.setFacing(Orient.axisOf(clicked) != Axis.Y ? clicked : look.getOppositeFace());
            case PLAYER_HORIZONTAL -> m.setFacing(look);
            case NONE -> {
            }
        }
        if (orient != null) orient.accept(m);
        if (item != null) m.onPlaced(item);
        if (player != null) m.onPlacedBy(player);
        block.setBlockData(type.shape().blockData(), true);
        add(m);
        return m;
    }

    /** Removes a machine and its block, dropping its contents. */
    public void destroy(Machine m) {
        Location c = m.center();
        m.onRemoved();
        remove(m);
        Block b = m.block();
        if (MachineType.Shape.isMachineBlock(b.getType())) b.setType(Material.AIR, true);
        World w = c.getWorld();
        w.spawnParticle(Particle.BLOCK, c, 30, 0.3, 0.3, 0.3, 0, m.type.particle().createBlockData());
        w.playSound(c, m.type.particle().createBlockData().getSoundGroup().getBreakSound(), 1f, 0.9f);
        markChunkDirty(m.pos);
    }

    /** Re-reads orientation-dependent state after the wrench turned a machine. */
    public void reoriented(Machine m) {
        // Re-applying the axis lets machines recompute anything derived from it.
        if (m.type.orient() == OrientKind.AXIS || m.type.orient() == OrientKind.AXIS_HORIZONTAL) m.setAxis(m.axis);
        m.spawnVisuals();
        markAround(m.pos);
        markChunkDirty(m.pos);
    }

    // --------------------------------------------------------------- solving

    public void markDirty(Machine m) {
        if (m.registered) dirty.add(m);
    }

    /** Marks every machine within two blocks: covers shafts, cog meshing and the machine itself. */
    public void markAround(Pos p) {
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = -2; dy <= 2; dy++)
                for (int dz = -2; dz <= 2; dz++) {
                    Machine m = machines.get(p.add(dx, dy, dz));
                    if (m != null) dirty.add(m);
                }
    }

    /** Every machine this one drives directly, with the speed ratio. */
    public List<Link> links(Machine m) {
        List<Link> out = new ArrayList<>();
        for (BlockFace f : Orient.SIX) {
            if (!m.hasShaftFace(f)) continue;
            Machine o = machines.get(m.pos.rel(f));
            BlockFace back = f.getOppositeFace();
            if (o != null && o.hasShaftFace(back)) {
                out.add(new Link(o, -(double) m.faceSign(f) / o.faceSign(back)));
            }
        }
        CogKind kind = m.cogKind();
        if (kind != CogKind.NONE) {
            BlockFace[] perp = Orient.perpendicular(m.axis);
            BlockFace a = perp[0];
            BlockFace b = perp[1];
            int[][] ortho1 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            int[][] diag = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
            int[][] ortho2 = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}};
            if (kind == CogKind.SMALL) {
                mesh(m, a, b, ortho1, CogKind.SMALL, -1, out);
                mesh(m, a, b, diag, CogKind.LARGE, -0.5, out);
            } else {
                mesh(m, a, b, diag, CogKind.SMALL, -2, out);
                mesh(m, a, b, ortho2, CogKind.LARGE, -1, out);
            }
        }
        out.addAll(m.extraLinks());
        return out;
    }

    private void mesh(Machine m, BlockFace a, BlockFace b, int[][] offsets, CogKind want, double factor, List<Link> out) {
        for (int[] o : offsets) {
            Pos p = m.pos.add(a.getModX() * o[0] + b.getModX() * o[1],
                    a.getModY() * o[0] + b.getModY() * o[1],
                    a.getModZ() * o[0] + b.getModZ() * o[1]);
            Machine other = machines.get(p);
            if (other != null && other.cogKind() == want && other.axis == m.axis) out.add(new Link(other, factor));
        }
    }

    /** Recomputes every network that contains a dirty machine. */
    private void solve() {
        if (dirty.isEmpty()) return;
        List<Machine> seeds = new ArrayList<>(dirty);
        dirty.clear();
        Set<Machine> visited = new HashSet<>();
        for (Machine seed : seeds) {
            if (!seed.registered || visited.contains(seed)) continue;
            solveFrom(seed, visited);
        }
    }

    private void solveFrom(Machine seed, Set<Machine> visited) {
        // Gather the connected component.
        List<Machine> comp = new ArrayList<>();
        Map<Machine, List<Link>> adj = new HashMap<>();
        Deque<Machine> queue = new ArrayDeque<>();
        queue.add(seed);
        visited.add(seed);
        while (!queue.isEmpty()) {
            Machine m = queue.poll();
            comp.add(m);
            List<Link> ls = links(m);
            adj.put(m, ls);
            for (Link l : ls) if (visited.add(l.other())) queue.add(l.other());
        }
        for (Machine m : comp) if (m.network != null) networks.remove(m.network);

        Network net = new Network(comp);
        Machine root = null;
        double best = 0;
        for (Machine m : comp) {
            double g = Math.abs(m.generatedSpeed());
            if (g > best) {
                best = g;
                root = m;
            }
        }
        // Keep the root's visual angle continuous across recomputes.
        if (root != null) net.theta = root.angle() - root.angleOffset;

        // Propagate speed ratios outwards from the root.
        Map<Machine, Double> ratio = new HashMap<>();
        Machine start = root != null ? root : seed;
        ratio.put(start, 1.0);
        Deque<Machine> q = new ArrayDeque<>();
        q.add(start);
        boolean jammed = false;
        String problem = null;
        while (!q.isEmpty()) {
            Machine m = q.poll();
            double r = ratio.get(m);
            for (Link l : adj.getOrDefault(m, List.of())) {
                double want = r * l.factor();
                Double have = ratio.get(l.other());
                if (have == null) {
                    ratio.put(l.other(), want);
                    q.add(l.other());
                } else if (Math.abs(have - want) > 1e-6 * Math.max(1, Math.abs(want))) {
                    jammed = true;
                    problem = "Gears are locked against each other";
                }
            }
        }

        if (root == null) {
            net.state = Network.State.STOPPED;
        } else {
            double rootSpeed = root.generatedSpeed();
            double capacity = 0;
            double usage = 0;
            for (Machine m : comp) {
                double r = ratio.getOrDefault(m, 0.0);
                double g = m.generatedSpeed();
                if (g != 0) {
                    capacity += m.capacityPerRpm() * Math.abs(g);
                    if (m != root && Math.signum(r * rootSpeed) != Math.signum(g)) {
                        jammed = true;
                        problem = "Two sources are turning against each other";
                    }
                }
                double s = Math.abs(r * rootSpeed);
                if (s > MAX_RPM + 1e-6) {
                    jammed = true;
                    problem = "Something is spinning faster than " + (int) MAX_RPM + " RPM";
                }
                usage += m.impactPerRpm() * s;
            }
            net.root = root;
            net.rootSpeed = rootSpeed;
            net.capacity = capacity;
            net.usage = usage;
            net.problem = problem;
            net.state = jammed ? Network.State.JAMMED
                    : usage > capacity ? Network.State.OVERSTRESSED
                    : Network.State.RUNNING;
        }
        networks.add(net);
        boolean running = net.running();
        for (Machine m : comp) {
            m.network = net;
            m.ratio = ratio.getOrDefault(m, 0.0);
            m.setSpeed(running ? m.ratio * net.rootSpeed : 0);
        }
    }

    // ------------------------------------------------------------------ tick

    public void tick() {
        tick++;
        solve();
        for (Network n : networks) n.advance();
        for (Machine m : new ArrayList<>(machines.values())) {
            if (!m.registered) continue;
            try {
                m.tick(tick);
                m.visualTick(tick);
            } catch (RuntimeException e) {
                if (!warnedTickError) {
                    plugin.getLogger().log(Level.WARNING, "Error ticking " + m.type.id() + " at " + m.pos, e);
                    warnedTickError = true;
                }
            }
        }
        if (!movers.isEmpty()) {
            for (Mover mv : new ArrayList<>(movers)) {
                boolean going;
                try {
                    going = mv.tick(tick);
                } catch (RuntimeException e) {
                    plugin.getLogger().log(Level.WARNING, "Error moving a build; putting it down", e);
                    try {
                        mv.land();
                    } catch (RuntimeException ignored) {
                        // already reported
                    }
                    going = false;
                }
                if (!going) movers.remove(mv);
            }
        }
        if (tick % 20 == 0) {
            problemParticles();
            flushChunks();
        }
        if (tick % 100 == 0) validate();
    }

    private void problemParticles() {
        for (Machine m : machines.values()) {
            Network n = m.network;
            if (n == null || n.state == Network.State.RUNNING || n.state == Network.State.STOPPED) continue;
            if (m.generatedSpeed() == 0 && m.impactPerRpm() == 0 && Math.random() > 0.3) continue;
            Location c = m.center().add(0, 0.6, 0);
            c.getWorld().spawnParticle(n.state == Network.State.JAMMED ? Particle.LARGE_SMOKE : Particle.SMOKE,
                    c, 2, 0.2, 0.1, 0.2, 0.01);
        }
    }

    /** Drops machines whose block was removed behind our back, and restores lost visuals. */
    private void validate() {
        for (Machine m : new ArrayList<>(machines.values())) {
            World w = m.world();
            if (w == null || !w.isChunkLoaded(m.pos.x() >> 4, m.pos.z() >> 4)) continue;
            if (!fixBlock(m.block(), m.type)) {
                m.onRemoved();
                remove(m);
                markChunkDirty(m.pos);
            } else if (!m.visualsValid()) {
                m.spawnVisuals();
            }
        }
    }

    /**
     * Whether {@code b} still holds a machine of {@code type}. A machine block
     * of the other shape is swapped over (conveyors used to be full blocks).
     */
    private static boolean fixBlock(Block b, MachineType type) {
        Material want = type.shape().material();
        if (b.getType() == want) return true;
        if (!MachineType.Shape.isMachineBlock(b.getType())) return false;
        b.setBlockData(type.shape().blockData(), false);
        return true;
    }

    // ----------------------------------------------------------- persistence

    public void markChunkDirty(Pos p) {
        dirtyChunks.add(p.chunk());
    }

    public void flush() {
        flushChunks();
    }

    private void flushChunks() {
        if (dirtyChunks.isEmpty()) return;
        for (Pos.ChunkPos cp : dirtyChunks) {
            World w = Bukkit.getWorld(cp.world());
            if (w != null && w.isChunkLoaded(cp.cx(), cp.cz())) saveChunk(w.getChunkAt(cp.cx(), cp.cz()));
        }
        dirtyChunks.clear();
    }

    public void saveChunk(Chunk chunk) {
        Pos.ChunkPos cp = new Pos.ChunkPos(chunk.getWorld().getUID(), chunk.getX(), chunk.getZ());
        Set<Machine> set = byChunk.getOrDefault(cp, Set.of());
        PersistentDataContainer pdc = chunk.getPersistentDataContainer();
        if (set.isEmpty()) {
            pdc.remove(machinesKey);
            return;
        }
        List<PersistentDataContainer> list = new ArrayList<>(set.size());
        for (Machine m : set) {
            PersistentDataContainer c = pdc.getAdapterContext().newPersistentDataContainer();
            c.set(kType, PersistentDataType.STRING, m.type.id());
            c.set(kX, PersistentDataType.INTEGER, m.pos.x());
            c.set(kY, PersistentDataType.INTEGER, m.pos.y());
            c.set(kZ, PersistentDataType.INTEGER, m.pos.z());
            c.set(kAxis, PersistentDataType.STRING, m.axis.name());
            c.set(kFacing, PersistentDataType.STRING, m.facing.name());
            PersistentDataContainer data = c.getAdapterContext().newPersistentDataContainer();
            m.save(data);
            c.set(kData, PersistentDataType.TAG_CONTAINER, data);
            list.add(c);
        }
        pdc.set(machinesKey, PersistentDataType.LIST.dataContainers(), list);
    }

    public void loadChunk(Chunk chunk) {
        PersistentDataContainer pdc = chunk.getPersistentDataContainer();
        List<PersistentDataContainer> list = pdc.get(machinesKey, PersistentDataType.LIST.dataContainers());
        if (list == null) return;
        UUID world = chunk.getWorld().getUID();
        for (PersistentDataContainer c : list) {
            try {
                MachineType type = MachineType.byId(c.get(kType, PersistentDataType.STRING));
                if (type == null) continue;
                Pos pos = new Pos(world, c.get(kX, PersistentDataType.INTEGER), c.get(kY, PersistentDataType.INTEGER),
                        c.get(kZ, PersistentDataType.INTEGER));
                if (machines.containsKey(pos)) continue;
                if (!fixBlock(pos.block(), type)) continue;
                Machine m = type.create(this, pos);
                BlockFace facing = BlockFace.valueOf(c.getOrDefault(kFacing, PersistentDataType.STRING, "UP"));
                Axis axis = Axis.valueOf(c.getOrDefault(kAxis, PersistentDataType.STRING, "Y"));
                m.setFacing(facing);
                m.setAxis(axis);
                PersistentDataContainer data = c.get(kData, PersistentDataType.TAG_CONTAINER);
                if (data != null) m.load(data);
                machines.put(pos, m);
                byChunk.computeIfAbsent(pos.chunk(), k -> new HashSet<>()).add(m);
                m.registered = true;
                m.spawnVisuals();
                markAround(pos);
                neighborsChanged(pos);
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Skipping a broken machine entry in chunk "
                        + chunk.getX() + "," + chunk.getZ(), e);
            }
        }
    }

    public void unloadChunk(Chunk chunk) {
        Pos.ChunkPos cp = new Pos.ChunkPos(chunk.getWorld().getUID(), chunk.getX(), chunk.getZ());
        Set<Machine> set = byChunk.get(cp);
        if (set == null) return;
        saveChunk(chunk);
        dirtyChunks.remove(cp);
        for (Machine m : new ArrayList<>(set)) remove(m);
    }

    public void loadAll() {
        for (World w : Bukkit.getWorlds()) for (Chunk c : w.getLoadedChunks()) loadChunk(c);
    }

    public void shutdown() {
        // Moving builds go back into the world first, so they're saved as blocks.
        for (Machine m : new ArrayList<>(machines.values())) {
            try {
                m.beforeShutdown();
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Error stopping " + m.type.id() + " at " + m.pos, e);
            }
        }
        for (Mover mv : new ArrayList<>(movers)) {
            try {
                mv.land();
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Error putting a moving build down", e);
            }
        }
        movers.clear();
        Set<Pos.ChunkPos> chunks = new HashSet<>(byChunk.keySet());
        for (Pos.ChunkPos cp : chunks) {
            World w = Bukkit.getWorld(cp.world());
            if (w != null && w.isChunkLoaded(cp.cx(), cp.cz())) saveChunk(w.getChunkAt(cp.cx(), cp.cz()));
        }
        for (Machine m : new ArrayList<>(machines.values())) m.despawnVisuals();
        machines.clear();
        byChunk.clear();
        networks.clear();
    }
}
