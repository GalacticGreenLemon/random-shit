package dev.kinetic.listener;

import dev.kinetic.item.KItem;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.machine.impl.Conveyor;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Connecting a belt between two shafts. Holding a Conveyor Belt, right-click
 * a level shaft to start, then a second shaft in line with it: level with the
 * first, or exactly 45° up or down from it. The shafts become the belt's
 * pulleys and the blocks between fill with belt, one Conveyor Belt item per
 * block. Click the first shaft again to cancel. Sneaking places belt
 * segments one by one, as before.
 */
public final class BeltListener implements Listener {
    private static final Particle.DustOptions START = new Particle.DustOptions(Color.fromRGB(0xF2C94C), 0.8f);
    private static final Particle.DustOptions PATH = new Particle.DustOptions(Color.fromRGB(0xF2C94C), 0.5f);
    private static final Particle.DustOptions BAD = new Particle.DustOptions(Color.fromRGB(0xE5484D), 0.5f);
    /** How long a started belt waits for its second shaft. */
    private static final int TIMEOUT = 20 * 60;

    private record Start(World world, Block block, Axis axis, int tick) {
    }

    private static MachineManager manager;
    private static final Map<UUID, Start> started = new HashMap<>();
    private static final Map<UUID, Integer> lastClick = new HashMap<>();

    public BeltListener(MachineManager manager) {
        BeltListener.manager = manager;
    }

    /** Whether this player's current click was already used for a belt (so nothing else acts on it). */
    public static boolean consumed(Player p) {
        Integer last = lastClick.get(p.getUniqueId());
        return last != null && Bukkit.getCurrentTick() - last <= 2;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        Player p = e.getPlayer();
        if (!KItem.CONVEYOR.matches(p.getInventory().getItemInMainHand())) return;
        if (consumed(p)) {
            // The same click again: the off hand's copy, or the use-item echo that follows it.
            cancel(e);
            return;
        }
        if (e.getHand() != EquipmentSlot.HAND || p.isSneaking()) return;
        if (p.getGameMode() == GameMode.ADVENTURE || p.getGameMode() == GameMode.SPECTATOR) return;
        Block b = e.getClickedBlock();
        Machine m = manager.at(b);
        if (m == null || m.type() != MachineType.SHAFT || m.axis() == Axis.Y) return; // placing a belt as usual
        used(e, p);
        UUID id = p.getUniqueId();
        Start s = started.get(id);
        if (s != null && !valid(s, p)) s = null;

        if (s == null) {
            started.put(id, new Start(b.getWorld(), b, m.axis(), Bukkit.getCurrentTick()));
            p.sendActionBar(Component.text("Belt started: now click a second shaft in line with this one",
                    NamedTextColor.YELLOW));
            p.playSound(b.getLocation().add(0.5, 0.5, 0.5), Sound.BLOCK_WOOL_PLACE, 0.8f, 1.2f);
            return;
        }
        if (s.block.equals(b)) {
            started.remove(id);
            p.sendActionBar(Component.text("Belt cancelled", NamedTextColor.GRAY));
            return;
        }
        String problem = connect(p, s, b, m);
        if (problem != null) {
            p.sendActionBar(Component.text(problem, NamedTextColor.RED));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.7f);
            return;
        }
        started.remove(id);
    }

    /** The shape between a started shaft and {@code end}: direction, rise per block and length. */
    private record Path(BlockFace facing, int slope, int length) {
    }

    /** Works out the belt from the start shaft to {@code end}, or explains why there can't be one. */
    private static Object path(Start s, Block end, Axis endAxis) {
        Block a = s.block;
        if (endAxis != s.axis) return "The two shafts must point the same way";
        int along = s.axis == Axis.X ? end.getX() - a.getX() : end.getZ() - a.getZ();
        if (along != 0) return "The second shaft must be in line with the first (straight ahead of its side)";
        int run = s.axis == Axis.X ? end.getZ() - a.getZ() : end.getX() - a.getX();
        int rise = end.getY() - a.getY();
        if (run == 0) return "Belts can't go straight up";
        if (rise != 0 && Math.abs(rise) != Math.abs(run)) {
            return "Belts can be level or 45° (as far up as along): this one rises " + Math.abs(rise)
                    + " over " + Math.abs(run);
        }
        int length = Math.abs(run) + 1;
        if (length > Conveyor.MAX_LENGTH) return "Too long: belts are at most " + Conveyor.MAX_LENGTH + " blocks";
        BlockFace facing = s.axis == Axis.X ? (run > 0 ? BlockFace.SOUTH : BlockFace.NORTH)
                : (run > 0 ? BlockFace.EAST : BlockFace.WEST);
        return new Path(facing, Integer.signum(rise), length);
    }

    private static Block at(Block start, Path path, int i) {
        return start.getRelative(path.facing, i).getRelative(0, path.slope * i, 0);
    }

    /** Builds the belt, or returns what stopped it. */
    private static String connect(Player p, Start s, Block end, Machine endShaft) {
        Object shape = path(s, end, endShaft.axis());
        if (shape instanceof String problem) return problem;
        Path path = (Path) shape;
        Machine startShaft = manager.at(s.block);
        if (startShaft == null || startShaft.type() != MachineType.SHAFT || startShaft.axis() != s.axis) {
            return "The first shaft is gone: click a shaft to start again";
        }
        for (int i = 1; i < path.length - 1; i++) {
            Block b = at(s.block, path, i);
            if (manager.at(b) != null || MachineType.Shape.isMachineBlock(b.getType()) || !b.isReplaceable()) {
                return "Something's in the way at " + b.getX() + " " + b.getY() + " " + b.getZ();
            }
        }
        boolean creative = p.getGameMode() == GameMode.CREATIVE;
        int have = count(p.getInventory());
        if (!creative && have < path.length) {
            return "This belt needs " + path.length + " Conveyor Belts (you have " + have + ")";
        }
        // Ask protection plugins about every block the belt will take.
        for (int i = 0; i < path.length; i++) {
            Block b = at(s.block, path, i);
            if (i == 0 || i == path.length - 1) {
                if (manager.checkBreak(b, p).isCancelled()) return "You can't build there";
                continue;
            }
            BlockState replaced = b.getState();
            BlockPlaceEvent check = new BlockPlaceEvent(b, replaced, b.getRelative(BlockFace.DOWN),
                    p.getInventory().getItemInMainHand(), p, true, EquipmentSlot.HAND);
            Bukkit.getPluginManager().callEvent(check);
            if (check.isCancelled() || !check.canBuild()) return "You can't build there";
        }

        long id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        manager.remove(startShaft);
        manager.remove(endShaft);
        manager.markChunkDirty(startShaft.pos());
        manager.markChunkDirty(endShaft.pos());
        for (int i = 0; i < path.length; i++) {
            Block b = at(s.block, path, i);
            int part = i == 0 ? Conveyor.START : i == path.length - 1 ? Conveyor.END : Conveyor.MIDDLE;
            manager.place(MachineType.CONVEYOR, b, BlockFace.UP, p, null,
                    m -> ((Conveyor) m).joinBelt(id, part, path.slope, path.facing));
        }
        if (!creative) take(p.getInventory(), path.length);
        Block mid = at(s.block, path, path.length / 2);
        mid.getWorld().playSound(mid.getLocation().add(0.5, 0.5, 0.5), Sound.BLOCK_WOOL_PLACE, 1f, 0.8f);
        p.sendActionBar(Component.text("Connected a " + path.length + " block belt", NamedTextColor.GREEN));
        p.swingMainHand();
        return null;
    }

    private static int count(PlayerInventory inv) {
        int n = 0;
        for (ItemStack it : inv.getContents()) if (KItem.CONVEYOR.matches(it)) n += it.getAmount();
        return n;
    }

    /** Takes {@code n} belts, from the hand first. */
    private static void take(PlayerInventory inv, int n) {
        ItemStack hand = inv.getItemInMainHand();
        if (KItem.CONVEYOR.matches(hand)) {
            int k = Math.min(n, hand.getAmount());
            hand.subtract(k);
            n -= k;
        }
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length && n > 0; i++) {
            ItemStack it = contents[i];
            if (!KItem.CONVEYOR.matches(it)) continue;
            int k = Math.min(n, it.getAmount());
            it.subtract(k);
            n -= k;
        }
    }

    private static boolean valid(Start s, Player p) {
        if (Bukkit.getCurrentTick() - s.tick > TIMEOUT || s.world != p.getWorld()) return false;
        Machine m = manager.at(s.block);
        return m != null && m.type() == MachineType.SHAFT && m.axis() == s.axis;
    }

    /** Shows a started belt: the first shaft, and where the belt would go to the shaft the player looks at. */
    public void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            Start s = started.get(id);
            if (s == null) continue;
            if (!valid(s, p)) {
                started.remove(id);
                if (s.world == p.getWorld()) p.sendActionBar(Component.text("Belt cancelled", NamedTextColor.GRAY));
                continue;
            }
            if (!KItem.CONVEYOR.matches(p.getInventory().getItemInMainHand())) continue;
            box(p, s.block, START);
            Block look = p.getTargetBlockExact(8);
            Machine m = look == null ? null : manager.at(look);
            if (m == null || m.type() != MachineType.SHAFT || look.equals(s.block)) continue;
            Object shape = path(s, look, m.axis());
            if (shape instanceof Path path) {
                for (int i = 1; i < path.length; i++) {
                    Block b = at(s.block, path, i);
                    boolean ok = i == path.length - 1 || manager.at(b) == null && b.isReplaceable();
                    dot(p, b, ok ? PATH : BAD);
                }
            } else {
                box(p, look, BAD);
            }
        }
    }

    private static void box(Player p, Block b, Particle.DustOptions dust) {
        GlueListener.outline(p, b.getX(), b.getY(), b.getZ(), b.getX() + 1, b.getY() + 1, b.getZ() + 1, dust);
    }

    private static void dot(Player p, Block b, Particle.DustOptions dust) {
        p.spawnParticle(Particle.DUST, b.getLocation().add(0.5, 0.55, 0.5), 2, 0.15, 0.02, 0.15, 0, dust, true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        started.remove(e.getPlayer().getUniqueId());
        lastClick.remove(e.getPlayer().getUniqueId());
    }

    private static void used(PlayerInteractEvent e, Player p) {
        cancel(e);
        lastClick.put(p.getUniqueId(), Bukkit.getCurrentTick());
    }

    private static void cancel(PlayerInteractEvent e) {
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        e.setCancelled(true);
    }
}
