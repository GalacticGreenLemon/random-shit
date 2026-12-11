package dev.kinetic.listener;

import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageAbortEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Survival players can't break barriers, so mining a machine is simulated:
 * hold left-click and the server plays the crack animation and breaks it.
 */
public final class DigListener implements Listener {
    private final MachineManager manager;
    private final Map<UUID, Dig> digs = new HashMap<>();

    private static final class Dig {
        final Player player;
        final Machine machine;
        final int total;
        int t;
        int lastSwing = org.bukkit.Bukkit.getCurrentTick();

        Dig(Player player, Machine machine, int total) {
            this.player = player;
            this.machine = machine;
            this.total = total;
        }
    }

    public DigListener(MachineManager manager) {
        this.manager = manager;
    }

    @EventHandler
    public void onLeftClick(PlayerInteractEvent e) {
        if (e.getAction() != Action.LEFT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        Player p = e.getPlayer();
        if (p.getGameMode() != GameMode.SURVIVAL) return;
        Machine m = manager.at(e.getClickedBlock());
        if (m == null) return;
        ItemStack tool = p.getInventory().getItemInMainHand();
        boolean good = Tag.ITEMS_PICKAXES.isTagged(tool.getType()) || Tag.ITEMS_AXES.isTagged(tool.getType());
        int total = Math.max(3, good ? m.type().breakTicks() / 2 : m.type().breakTicks());
        Dig old = digs.put(p.getUniqueId(), new Dig(p, m, total));
        if (old != null && old.machine != m) clear(old);
    }

    /** Holding attack on a block keeps the arm swinging; when it stops, so does digging. */
    @EventHandler
    public void onSwing(PlayerAnimationEvent e) {
        Dig d = digs.get(e.getPlayer().getUniqueId());
        if (d != null) d.lastSwing = org.bukkit.Bukkit.getCurrentTick();
    }

    @EventHandler
    public void onAbort(BlockDamageAbortEvent e) {
        Dig d = digs.remove(e.getPlayer().getUniqueId());
        if (d != null) clear(d);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Dig d = digs.remove(e.getPlayer().getUniqueId());
        if (d != null) clear(d);
    }

    public void tick() {
        Iterator<Dig> it = digs.values().iterator();
        while (it.hasNext()) {
            Dig d = it.next();
            Player p = d.player;
            Block b = d.machine.block();
            Block looking = p.isOnline() ? p.getTargetBlockExact(6, FluidCollisionMode.NEVER) : null;
            boolean swinging = org.bukkit.Bukkit.getCurrentTick() - d.lastSwing <= 8;
            if (!d.machine.isRegistered() || !swinging || looking == null || !looking.equals(b)
                    || p.getGameMode() != GameMode.SURVIVAL) {
                clear(d);
                it.remove();
                continue;
            }
            d.t++;
            if (d.t % 4 == 1) {
                b.getWorld().playSound(d.machine.center(),
                        d.machine.type().particle().createBlockData().getSoundGroup().getHitSound(), 0.5f, 0.6f);
            }
            if (d.t >= d.total) {
                clear(d);
                it.remove();
                BlockBreakEvent check = manager.checkBreak(b, p);
                if (check.isCancelled()) continue;
                Location c = d.machine.center();
                manager.destroy(d.machine);
                if (check.isDropItems()) c.getWorld().dropItemNaturally(c, d.machine.type().item().stack());
                continue;
            }
            send(d, (float) d.t / d.total);
        }
    }

    private void send(Dig d, float progress) {
        Location loc = d.machine.block().getLocation();
        int id = -(5000 + (d.machine.pos().hashCode() & 0xFFFFF));
        for (Player viewer : loc.getWorld().getPlayers()) {
            if (viewer.getLocation().distanceSquared(loc) < 48 * 48) viewer.sendBlockDamage(loc, progress, id);
        }
    }

    private void clear(Dig d) {
        send(d, 0);
    }
}
