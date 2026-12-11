package dev.kinetic.listener;

import dev.kinetic.contraption.Glue;
import dev.kinetic.item.KItem;
import dev.kinetic.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Super Glue: right-click two corners to glue the box between them together;
 * sneak + right-click a glued block to unglue its box. Holding it shows the
 * glue nearby.
 */
public final class GlueListener implements Listener {
    /** The most blocks a glued box can be across. */
    public static final int MAX_SIDE = 24;
    private static final Particle.DustOptions GLUE = new Particle.DustOptions(Color.fromRGB(0x9BE36B), 0.7f);
    private static final Particle.DustOptions CORNER = new Particle.DustOptions(Color.fromRGB(0xFFE066), 0.9f);

    private final Map<UUID, Block> first = new HashMap<>();
    private final Map<UUID, Integer> lastClick = new HashMap<>();

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        if (!KItem.SUPER_GLUE.matches(e.getItem())) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        int now = Bukkit.getCurrentTick();
        Integer last = lastClick.put(p.getUniqueId(), now);
        if (last != null && now - last < 4) return; // the same click arriving twice
        Block b = e.getClickedBlock();
        Glue glue = Glue.of(b.getWorld());
        if (p.isSneaking()) {
            Glue.Box box = glue.at(b);
            if (box == null) {
                p.sendActionBar(Text.info("That block isn't glued"));
                return;
            }
            glue.remove(box);
            first.remove(p.getUniqueId());
            p.sendActionBar(Text.info("Unglued " + size(box)));
            p.playSound(p.getLocation(), Sound.BLOCK_SLIME_BLOCK_BREAK, 0.7f, 1.2f);
            return;
        }
        Block a = first.get(p.getUniqueId());
        if (a == null || !a.getWorld().equals(b.getWorld())) {
            first.put(p.getUniqueId(), b);
            p.sendActionBar(Text.info("First corner set. Right-click the opposite corner."));
            p.playSound(p.getLocation(), Sound.BLOCK_HONEY_BLOCK_HIT, 0.7f, 1.4f);
            return;
        }
        first.remove(p.getUniqueId());
        Glue.Box box = Glue.Box.of(a.getX(), a.getY(), a.getZ(), b.getX(), b.getY(), b.getZ());
        if (box.x2() - box.x1() >= MAX_SIDE || box.y2() - box.y1() >= MAX_SIDE || box.z2() - box.z1() >= MAX_SIDE) {
            p.sendActionBar(Text.info("Too big: glue at most " + MAX_SIDE + " blocks across. Start again."));
            return;
        }
        glue.add(box);
        p.sendActionBar(Text.info("Glued " + size(box) + " together. Sneak + right-click it to unglue."));
        p.playSound(p.getLocation(), Sound.BLOCK_SLIME_BLOCK_PLACE, 0.8f, 1.0f);
    }

    private static String size(Glue.Box b) {
        return "a " + (b.x2() - b.x1() + 1) + "x" + (b.y2() - b.y1() + 1) + "x" + (b.z2() - b.z1() + 1) + " box";
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        first.remove(e.getPlayer().getUniqueId());
        lastClick.remove(e.getPlayer().getUniqueId());
    }

    /** Every few ticks: players holding glue see the glued boxes around them. */
    public void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean holding = KItem.SUPER_GLUE.matches(p.getInventory().getItemInMainHand())
                    || KItem.SUPER_GLUE.matches(p.getInventory().getItemInOffHand());
            if (!holding) continue;
            World w = p.getWorld();
            Location at = p.getLocation();
            for (Glue.Box box : Glue.of(w).boxes()) {
                double cx = (box.x1() + box.x2() + 1) / 2.0, cy = (box.y1() + box.y2() + 1) / 2.0, cz = (box.z1() + box.z2() + 1) / 2.0;
                if (at.distanceSquared(new Location(w, cx, cy, cz)) > 40 * 40) continue;
                outline(p, box.x1(), box.y1(), box.z1(), box.x2() + 1, box.y2() + 1, box.z2() + 1, GLUE);
            }
            Block a = first.get(p.getUniqueId());
            if (a != null && a.getWorld().equals(w)) {
                outline(p, a.getX(), a.getY(), a.getZ(), a.getX() + 1, a.getY() + 1, a.getZ() + 1, CORNER);
            }
        }
    }

    /** Draws the twelve edges of a box, for one player only; forced so "Minimal" particles still shows it. */
    private static void outline(Player p, double x1, double y1, double z1, double x2, double y2, double z2,
                                Particle.DustOptions dust) {
        double[][] corners = {{x1, y1, z1}, {x2, y1, z1}, {x1, y2, z1}, {x1, y1, z2}, {x2, y2, z1}, {x2, y1, z2},
                {x1, y2, z2}, {x2, y2, z2}};
        int[][] edges = {{0, 1}, {0, 2}, {0, 3}, {1, 4}, {1, 5}, {2, 4}, {2, 6}, {3, 5}, {3, 6}, {4, 7}, {5, 7}, {6, 7}};
        World w = p.getWorld();
        for (int[] e : edges) {
            double[] a = corners[e[0]], b = corners[e[1]];
            double len = Math.abs(b[0] - a[0]) + Math.abs(b[1] - a[1]) + Math.abs(b[2] - a[2]);
            int steps = (int) Math.max(1, Math.ceil(len * 2));
            for (int i = 0; i <= steps; i++) {
                double t = (double) i / steps;
                p.spawnParticle(Particle.DUST, new Location(w, a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t,
                        a[2] + (b[2] - a[2]) * t), 1, 0, 0, 0, 0, dust, true);
            }
        }
    }
}
