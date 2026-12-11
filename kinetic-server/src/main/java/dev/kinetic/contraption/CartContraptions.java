package dev.kinetic.contraption;

import dev.kinetic.KineticPlugin;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.machine.impl.Windmill;
import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Rail;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Blocks carried by minecarts. A cart assembler lifts the build standing on
 * the rail above it onto a passing cart; the blocks become display entities
 * riding the cart (so the client moves them with it, smoothly, for free) and
 * turn with it on curves. Everything is stored on the cart itself, so it
 * survives the chunk unloading and server restarts.
 */
public final class CartContraptions implements Listener {
    private static final NamespacedKey BLOCKS = new NamespacedKey("kinetic", "cart_blocks");
    private static final NamespacedKey YAW = new NamespacedKey("kinetic", "cart_yaw");
    private static final NamespacedKey HEADING = new NamespacedKey("kinetic", "cart_heading");
    private static final NamespacedKey LIFT = new NamespacedKey("kinetic", "cart_lift");
    private static final NamespacedKey OWNER = new NamespacedKey("kinetic", "cart_owner");
    /** How high riders sit above a minecart's position; measured again once the displays ride. */
    private static final float SEAT_GUESS = 0.0625f;

    private final KineticPlugin plugin;
    private final MachineManager manager;
    private final Map<UUID, Ride> rides = new HashMap<>();
    private long ticks;

    /** One loaded cart and the blocks on it. */
    private final class Ride {
        final Minecart cart;
        final Contraption contraption;
        /** How far it has turned since it was loaded, degrees around +Y. */
        double yaw;
        /** The way along the track it faces (unit, horizontal). */
        double hx;
        double hz;
        /** The cart's height above the rail block when it was loaded. */
        final float lift;
        float seat = SEAT_GUESS;
        int age;
        /** Who loaded it: drills and saws on it only break what they could. */
        final UUID owner;
        /** The cart's velocity while a drill or saw holds it still. */
        Vector held;
        /** Something went into a chest riding it since it was last saved. */
        boolean dirty;

        Ride(Minecart cart, Contraption contraption, double yaw, double hx, double hz, float lift, UUID owner) {
            this.cart = cart;
            this.contraption = contraption;
            this.yaw = yaw;
            this.hx = hx;
            this.hz = hz;
            this.lift = lift;
            this.owner = owner;
        }

        void place() {
            // Offsets are from the rail block's corner; the cart sits at the
            // middle of its floor (plus lift), and the displays sit on the cart.
            contraption.setPivot(new Vector3f(0.5f, lift, 0.5f), new Vector3f(0, -seat, 0));
        }

        void spawn() {
            age = 0;
            place();
            contraption.spawnRiding(manager, cart, yaw);
        }
    }

    public CartContraptions(KineticPlugin plugin, MachineManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public boolean carries(Minecart cart) {
        return rides.containsKey(cart.getUniqueId()) || cart.getPersistentDataContainer().has(BLOCKS);
    }

    private int maxBlocks() {
        return Math.max(1, plugin.getConfig().getInt("contraptions.max-blocks", 256));
    }

    // ------------------------------------------------------------- load / unload

    /**
     * Lifts the build on top of {@code rail} onto {@code cart}, machines too.
     * Returns why it couldn't, or null. {@code owner} (if online) is asked
     * about protection, now and when drills on the cart break things.
     */
    public String assemble(Minecart cart, Block rail, UUID owner) {
        if (carries(cart)) return null;
        Player player = owner == null ? null : Bukkit.getPlayer(owner);
        Contraption.Result r = Contraption.assemble(manager, rail, BlockFace.UP, maxBlocks(), player, CarriedMachine.CARRIABLE);
        if (r.error() != null) return r.error();

        // Line the cart up with the rail so the blocks don't shift sideways.
        Vector v = cart.getVelocity();
        Location at = cart.getLocation();
        at.setX(rail.getX() + 0.5);
        at.setZ(rail.getZ() + 0.5);
        cart.teleport(at, TeleportFlag.EntityState.RETAIN_PASSENGERS);
        cart.setVelocity(v);

        double[] h = heading(v, rail);
        float lift = (float) (cart.getLocation().getY() - rail.getY());
        Ride ride = new Ride(cart, r.contraption(), 0, h[0], h[1], lift, owner);
        save(ride);
        rides.put(cart.getUniqueId(), ride);
        ride.spawn();
        return null;
    }

    /** Puts a cart's blocks back on top of {@code rail}, snapped to a quarter turn. */
    public void disassemble(Minecart cart, Block rail, boolean stop) {
        Ride ride = rides.remove(cart.getUniqueId());
        if (ride == null) ride = load(cart);
        if (ride == null) return;
        for (CarriedMachine m : ride.contraption.machines()) m.stop();
        ride.contraption.despawn();
        if (stop) {
            cart.setVelocity(new Vector());
            Location at = cart.getLocation();
            at.setX(rail.getX() + 0.5);
            at.setZ(rail.getZ() + 0.5);
            cart.teleport(at, TeleportFlag.EntityState.RETAIN_PASSENGERS);
        }
        ride.contraption.disassemble(manager, rail, ride.yaw, ride.owner);
        PersistentDataContainer pdc = cart.getPersistentDataContainer();
        pdc.remove(BLOCKS);
        pdc.remove(YAW);
        pdc.remove(HEADING);
        pdc.remove(LIFT);
        pdc.remove(OWNER);
    }

    /** The way a cart is going: from its motion, else along its rail. */
    private static double[] heading(Vector v, Block rail) {
        double len = Math.hypot(v.getX(), v.getZ());
        if (len > 1e-3) return new double[]{v.getX() / len, v.getZ() / len};
        if (rail.getBlockData() instanceof Rail r) {
            return switch (r.getShape()) {
                case EAST_WEST, ASCENDING_EAST, ASCENDING_WEST -> new double[]{1, 0};
                default -> new double[]{0, 1};
            };
        }
        return new double[]{0, 1};
    }

    // --------------------------------------------------------------- per tick

    public void tick() {
        ticks++;
        var it = rides.values().iterator();
        while (it.hasNext()) {
            Ride ride = it.next();
            Minecart cart = ride.cart;
            if (!cart.isValid()) {
                ride.contraption.despawn();
                it.remove();
                continue;
            }
            ride.age++;
            if (ride.age == 3) measureSeat(ride);
            if (ride.age % 40 == 0 && !ride.contraption.visualsValid()) ride.spawn();
            steer(ride);
            runMachines(ride);
        }
    }

    /**
     * Turns the machines riding a cart: windmills in the wind, mechanical
     * bearings with the cart's wheels; drills, saws and harvesters (on the
     * cart, or on a bearing's build riding it) work on whatever they run
     * into, holding the cart still until they're through. What they dig goes
     * into chests and barrels riding along.
     */
    private void runMachines(Ride ride) {
        List<CarriedMachine> machines = ride.contraption.machines();
        if (machines.isEmpty()) return;
        Minecart cart = ride.cart;
        Vector v = cart.getVelocity();
        double speed = Math.hypot(v.getX(), v.getZ());
        boolean moving = speed > 0.01 || ride.held != null;
        double forward = v.getX() * ride.hx + v.getZ() * ride.hz;
        Location at = cart.getLocation();
        Player owner = ride.owner == null ? null : Bukkit.getPlayer(ride.owner);
        boolean admin = ride.owner == null;
        CarriedMachine.Frame frame = ride.contraption.machineFrame(ride.yaw);
        Consumer<ItemStack> chests = ride.contraption.sink(at);
        Consumer<ItemStack> sink = chests == null ? null : s -> {
            chests.accept(s);
            ride.dirty = true;
        };
        boolean working = false;
        for (CarriedMachine m : machines) {
            switch (m.type) {
                case WINDMILL -> m.rpm = m.sub == null ? 0
                        : Windmill.windRpm(m.sub.sailCount(), at.getY(), cart.getWorld().hasStorm())
                        * Windmill.spinSign(m.facing, m.reverse);
                // Geared to the wheels: a quarter turn per block travelled, up to 24 RPM.
                // While its drills bore through what's ahead it keeps turning with the cart held.
                case MECHANICAL_BEARING -> {
                    double wheels = m.sub == null || ride.held != null ? 0
                            : Math.copySign(Math.min(24, speed * 20 * 15), forward);
                    if (wheels != 0) m.boreRpm = Math.copySign(Math.max(8, Math.abs(wheels)), wheels);
                    m.rpm = m.sweep > 0 ? m.boreRpm : wheels;
                }
                default -> {
                    if (moving) working |= m.work(manager, at, frame, owner, admin, ticks, sink);
                    else m.stop();
                    m.rpm = moving ? 48 : 0;
                }
            }
            if (m.sub != null && m.sub.hasTools()) {
                // Tools on a bearing's build: they sweep round with it as well as moving with the cart.
                boolean turning = m.rpm != 0;
                boolean busy = false;
                Location subAt = m.subAnchor(at, frame);
                CarriedMachine.Frame subFrame = m.subFrame(frame);
                for (CarriedMachine tool : m.sub.machines()) {
                    if (!tool.isTool()) continue;
                    if (moving || turning || tool.busy()) busy |= tool.work(manager, subAt, subFrame, owner, admin, ticks, sink);
                    else tool.stop();
                    tool.rpm = moving || turning || busy ? 48 : 0;
                }
                if (busy) {
                    m.rpm = 0; // the bearing waits for its drill, and so does the cart
                    // Then turns once more all the way round, so it clears the whole face ahead.
                    if (m.type == MachineType.MECHANICAL_BEARING) m.sweep = (int) Math.ceil(1200 / Math.abs(m.boreRpm));
                    working = true;
                } else if (m.sweep > 0) {
                    m.sweep--;
                    working = true;
                }
            }
        }
        ride.contraption.tickMachines(ride.yaw);
        if (working) {
            if (ride.held == null) ride.held = v.clone();
            cart.setVelocity(new Vector());
        } else if (ride.held != null) {
            cart.setVelocity(ride.held);
            ride.held = null;
        }
        if (ride.dirty && ticks % 20 == 0) {
            save(ride);
            ride.dirty = false;
        }
    }

    /** Checks how high the displays really sit on the cart, and corrects for it. */
    private void measureSeat(Ride ride) {
        List<Display> ds = ride.contraption.displays();
        if (ds.isEmpty() || !ds.getFirst().isValid()) return;
        float seat = (float) (ds.getFirst().getLocation().getY() - ride.cart.getLocation().getY());
        if (Math.abs(seat - ride.seat) < 1e-3) return;
        ride.seat = seat;
        ride.place();
        ride.contraption.rotate(ride.yaw, 0);
    }

    /** Turns the blocks to follow the track. Backing up doesn't turn them round. */
    private void steer(Ride ride) {
        Vector v = ride.cart.getVelocity();
        double len = Math.hypot(v.getX(), v.getZ());
        if (len < 0.01) return;
        double dx = v.getX() / len;
        double dz = v.getZ() / len;
        if (dx * ride.hx + dz * ride.hz < 0) {
            dx = -dx;
            dz = -dz;
        }
        // Signed turn from the old heading to the new one, as a rotation around +Y.
        double turn = -Math.toDegrees(Math.atan2(ride.hx * dz - ride.hz * dx, ride.hx * dx + ride.hz * dz));
        if (Math.abs(turn) < 2) return;
        ride.yaw += turn;
        ride.hx = dx;
        ride.hz = dz;
        ride.contraption.rotate(ride.yaw, 3);
        PersistentDataContainer pdc = ride.cart.getPersistentDataContainer();
        pdc.set(YAW, PersistentDataType.DOUBLE, ride.yaw);
        pdc.set(HEADING, PersistentDataType.STRING, ride.hx + "," + ride.hz);
    }

    // ------------------------------------------------------------ persistence

    private void save(Ride ride) {
        PersistentDataContainer pdc = ride.cart.getPersistentDataContainer();
        pdc.set(BLOCKS, PersistentDataType.LIST.strings(), ride.contraption.serialize());
        pdc.set(YAW, PersistentDataType.DOUBLE, ride.yaw);
        pdc.set(HEADING, PersistentDataType.STRING, ride.hx + "," + ride.hz);
        pdc.set(LIFT, PersistentDataType.FLOAT, ride.lift);
        if (ride.owner != null) pdc.set(OWNER, PersistentDataType.STRING, ride.owner.toString());
    }

    private Ride load(Minecart cart) {
        PersistentDataContainer pdc = cart.getPersistentDataContainer();
        List<String> lines = pdc.get(BLOCKS, PersistentDataType.LIST.strings());
        if (lines == null) return null;
        double yaw = pdc.getOrDefault(YAW, PersistentDataType.DOUBLE, 0.0);
        String[] h = pdc.getOrDefault(HEADING, PersistentDataType.STRING, "0,1").split(",");
        float lift = pdc.getOrDefault(LIFT, PersistentDataType.FLOAT, 0f);
        UUID owner = null;
        try {
            String o = pdc.get(OWNER, PersistentDataType.STRING);
            if (o != null) owner = UUID.fromString(o);
        } catch (IllegalArgumentException ignored) {
            // no owner: its drills stay idle
        }
        double hx = 0;
        double hz = 1;
        try {
            hx = Double.parseDouble(h[0]);
            hz = Double.parseDouble(h[1]);
        } catch (RuntimeException ignored) {
            // keep the default heading
        }
        return new Ride(cart, Contraption.deserialize(Axis.Y, lines), yaw, hx, hz, lift, owner);
    }

    private void track(Minecart cart) {
        if (rides.containsKey(cart.getUniqueId())) return;
        Ride ride = load(cart);
        if (ride == null) return;
        rides.put(cart.getUniqueId(), ride);
        ride.spawn();
    }

    /** Picks up carts already in loaded chunks (plugin start). */
    public void loadAll() {
        for (World w : Bukkit.getWorlds()) {
            for (Minecart cart : w.getEntitiesByClass(Minecart.class)) track(cart);
        }
    }

    public void shutdown() {
        for (Ride ride : rides.values()) {
            if (ride.dirty) save(ride);
            ride.contraption.despawn();
        }
        rides.clear();
    }

    @EventHandler
    public void onLoad(EntitiesLoadEvent e) {
        for (Entity ent : e.getEntities()) if (ent instanceof Minecart cart) track(cart);
    }

    @EventHandler
    public void onUnload(EntitiesUnloadEvent e) {
        for (Entity ent : e.getEntities()) {
            if (!(ent instanceof Minecart)) continue;
            Ride ride = rides.remove(ent.getUniqueId());
            if (ride == null) continue;
            if (ride.dirty) save(ride);
            ride.contraption.despawn();
        }
    }

    /** A loaded cart broken by a player or anything else puts its blocks down where it is. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDestroy(VehicleDestroyEvent e) {
        if (!(e.getVehicle() instanceof Minecart cart) || !carries(cart)) return;
        disassemble(cart, cart.getLocation().getBlock(), false);
    }

    /**
     * A loaded cart removed any other way (killed, burnt, exploded, fell out of
     * the world) still puts its blocks down, or drops them where there's no room.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRemove(EntityRemoveEvent e) {
        if (!(e.getEntity() instanceof Minecart cart)) return;
        if (e.getCause() == EntityRemoveEvent.Cause.UNLOAD || e.getCause() == EntityRemoveEvent.Cause.PLAYER_QUIT) return;
        if (!carries(cart)) return;
        disassemble(cart, cart.getLocation().getBlock(), false);
    }

    /** The cart's seat is taken by the blocks. */
    @EventHandler(ignoreCancelled = true)
    public void onEnter(VehicleEnterEvent e) {
        if (e.getVehicle() instanceof Minecart cart && !(e.getEntered() instanceof Display) && carries(cart)) {
            e.setCancelled(true);
        }
    }

    public int loadedCount() {
        return rides.size();
    }
}
