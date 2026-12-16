package dev.kinetic.listener;

import dev.kinetic.item.KItem;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.impl.ArmTargets;
import dev.kinetic.machine.impl.MechanicalArm;
import dev.kinetic.machine.impl.MechanicalArm.Target;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Choosing what a Mechanical Arm works with. Holding an arm, right-click
 * blocks to mark them: once for an input (blue), again for an output
 * (orange), again to unmark. Placing the arm links it to the marked blocks
 * within its reach. To change a placed arm, right-click it with a wrench (or
 * another arm), click blocks the same way, and right-click it again when done.
 * Sneaking skips all this, so the arm (or the wrench) works as usual.
 */
public final class ArmListener implements Listener {
    private static final Particle.DustOptions IN = new Particle.DustOptions(Color.fromRGB(0x58A6FF), 0.8f);
    private static final Particle.DustOptions OUT = new Particle.DustOptions(Color.fromRGB(0xFFA23A), 0.8f);
    private static final Particle.DustOptions ARM = new Particle.DustOptions(Color.fromRGB(0xF2F2F2), 0.6f);
    private static final TextColor IN_TEXT = TextColor.color(0x58A6FF);
    private static final TextColor OUT_TEXT = TextColor.color(0xFFA23A);

    private static MachineManager manager;
    /** Blocks marked while holding an arm, waiting for it to be placed. */
    private static final Map<UUID, List<Target>> pending = new HashMap<>();
    private static final Map<UUID, World> pendingWorld = new HashMap<>();
    /** The placed arm each player is changing. */
    private static final Map<UUID, MechanicalArm> editing = new HashMap<>();
    /** Arms whose targets a player asked to see, and until which tick. */
    private static final Map<UUID, MechanicalArm> flashArm = new HashMap<>();
    private static final Map<UUID, Integer> flashUntil = new HashMap<>();
    private static final Map<UUID, Integer> lastClick = new HashMap<>();
    private static final Map<UUID, Integer> lastSaid = new HashMap<>();

    public ArmListener(MachineManager manager) {
        ArmListener.manager = manager;
    }

    /** Whether this player's current click was already used for an arm (so nothing else acts on it). */
    public static boolean consumed(Player p) {
        Integer last = lastClick.get(p.getUniqueId());
        return last != null && Bukkit.getCurrentTick() - last <= 2;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        Player p = e.getPlayer();
        KItem item = KItem.of(p.getInventory().getItemInMainHand());
        if (item != KItem.MECHANICAL_ARM && item != KItem.WRENCH) return;
        if (consumed(p)) {
            // The same click again: the off hand's copy, or the use-item echo that follows it.
            cancel(e);
            return;
        }
        if (e.getHand() != EquipmentSlot.HAND || p.isSneaking()) return;
        UUID id = p.getUniqueId();
        Block b = e.getClickedBlock();
        Machine m = manager.at(b);
        MechanicalArm edited = editing.get(id);
        if (edited != null && !edited.isRegistered()) {
            editing.remove(id);
            edited = null;
        }

        if (m instanceof MechanicalArm arm) {
            used(e, p);
            if (edited == arm) stopEditing(p);
            else startEditing(p, arm);
            return;
        }
        if (item == KItem.WRENCH && edited == null) return; // an ordinary wrench click
        boolean canIn = ArmTargets.canTakeFrom(manager, b);
        boolean canOut = ArmTargets.canPutInto(manager, b);
        if (!canIn && !canOut) return; // not something an arm uses: place the arm as usual
        used(e, p);

        if (edited != null && !edited.inRange(b)) {
            say(p, Component.text("Too far from this arm: " + (int) MechanicalArm.RANGE + " blocks at most", NamedTextColor.RED));
            return;
        }
        if (manager.checkBreak(b, p).isCancelled()) {
            say(p, Component.text("You can't use that block", NamedTextColor.RED));
            return;
        }
        List<Target> list = edited != null ? new ArrayList<>(edited.targets()) : pendingFor(p);
        int at = -1;
        for (int i = 0; i < list.size(); i++) if (list.get(i).same(b)) at = i;
        Boolean now = at < 0 ? null : list.get(at).input();
        // Cycle: input, output, unmarked (skipping what the block can't do).
        Boolean next;
        if (now == null) next = canIn ? Boolean.TRUE : Boolean.FALSE;
        else if (now) next = canOut ? Boolean.FALSE : null;
        else next = null;
        if (at >= 0) list.remove(at);
        if (next != null) {
            if (list.size() >= MechanicalArm.MAX_TARGETS) {
                say(p, Component.text("An arm works with " + MechanicalArm.MAX_TARGETS + " blocks at most", NamedTextColor.RED));
                return;
            }
            list.add(at >= 0 ? Math.min(at, list.size()) : list.size(), new Target(b.getX(), b.getY(), b.getZ(), next));
        }
        if (edited != null) {
            edited.setTargets(list);
            edited.edited();
        } else {
            pending.put(id, list);
            pendingWorld.put(id, b.getWorld());
        }
        String name = blockName(b);
        if (next == null) say(p, Component.text("Unmarked " + name, NamedTextColor.GRAY));
        else if (next) say(p, Component.text("Input: the arm takes items out of this " + name, IN_TEXT));
        else say(p, Component.text("Output: the arm puts items into this " + name, OUT_TEXT));
        p.playSound(b.getLocation().add(0.5, 0.5, 0.5), Sound.UI_BUTTON_CLICK, 0.4f, next == null ? 0.8f : next ? 1.3f : 1.6f);
    }

    private static List<Target> pendingFor(Player p) {
        UUID id = p.getUniqueId();
        if (pendingWorld.get(id) != p.getWorld()) {
            pending.remove(id);
            pendingWorld.remove(id);
        }
        return new ArrayList<>(pending.getOrDefault(id, List.of()));
    }

    private static void used(PlayerInteractEvent e, Player p) {
        cancel(e);
        lastClick.put(p.getUniqueId(), Bukkit.getCurrentTick());
        p.swingMainHand();
    }

    private static void cancel(PlayerInteractEvent e) {
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        e.setCancelled(true);
    }

    private static void say(Player p, Component c) {
        p.sendActionBar(c);
        lastSaid.put(p.getUniqueId(), Bukkit.getCurrentTick());
    }

    /** Whether an arm message was shown to {@code p} in the last two seconds (the wrench readout waits for it). */
    public static boolean recentlySaid(Player p) {
        Integer t = lastSaid.get(p.getUniqueId());
        return t != null && Bukkit.getCurrentTick() - t < 40;
    }

    private static String blockName(Block b) {
        Machine m = manager.at(b);
        if (m != null) return m.type().item().displayName().toLowerCase(java.util.Locale.ROOT);
        return b.getType().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }

    // -------------------------------------------------------------- editing

    private static void startEditing(Player p, MechanicalArm arm) {
        editing.put(p.getUniqueId(), arm);
        say(p, Component.text("Editing this arm: right-click blocks to mark them, then this arm again when done",
                NamedTextColor.YELLOW));
        p.playSound(arm.center(), Sound.BLOCK_LEVER_CLICK, 0.5f, 1.4f);
    }

    private static void stopEditing(Player p) {
        MechanicalArm arm = editing.remove(p.getUniqueId());
        if (arm == null) return;
        say(p, Component.text("Done: " + counts(arm),
                NamedTextColor.GREEN));
        p.playSound(arm.center(), Sound.BLOCK_LEVER_CLICK, 0.5f, 1.0f);
    }

    /** Links a just-placed arm to what its placer marked. */
    public static void bind(Player p, MechanicalArm arm) {
        List<Target> marked = pendingFor(p);
        pending.remove(p.getUniqueId());
        pendingWorld.remove(p.getUniqueId());
        if (marked.isEmpty()) {
            say(p, Component.text("Right-click the arm with a wrench, then the blocks it should use", NamedTextColor.YELLOW));
            return;
        }
        List<Target> kept = new ArrayList<>();
        int far = 0;
        for (Target t : marked) {
            if (arm.inRange(t.block(arm.world()))) kept.add(t);
            else far++;
        }
        arm.setTargets(kept);
        String text = "Arm linked: " + counts(arm);
        if (far > 0) text += " (" + far + " too far away, left out)";
        say(p, Component.text(text, far > 0 ? NamedTextColor.YELLOW : NamedTextColor.GREEN));
    }

    /** Shows a player an arm's targets for a few seconds (right-click it with an empty hand). */
    public static void flash(Player p, MechanicalArm arm) {
        flashArm.put(p.getUniqueId(), arm);
        flashUntil.put(p.getUniqueId(), Bukkit.getCurrentTick() + 100);
        say(p, Component.text(plural(arm.count(true), "input"), IN_TEXT)
                .append(Component.text(", ", NamedTextColor.GRAY))
                .append(Component.text(plural(arm.count(false), "output"), OUT_TEXT))
                .append(Component.text(". Right-click it with a wrench to change them.", NamedTextColor.GRAY)));
    }

    // -------------------------------------------------------------- drawing

    private static String counts(MechanicalArm arm) {
        return plural(arm.count(true), "input") + ", " + plural(arm.count(false), "output");
    }

    private static String plural(int n, String word) {
        return n + " " + word + (n == 1 ? "" : "s");
    }

    /** Every few ticks: outlines for what each player is marking, editing or asked to see. */
    public void tick() {
        int now = Bukkit.getCurrentTick();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            MechanicalArm edited = editing.get(id);
            if (edited != null && (!edited.isRegistered() || !edited.world().equals(p.getWorld())
                    || edited.center().distanceSquared(p.getLocation()) > 32 * 32)) {
                editing.remove(id);
                say(p, Component.text("Stopped editing the arm", NamedTextColor.GRAY));
                edited = null;
            }
            if (edited != null) {
                draw(p, edited.targets());
                box(p, edited.block(), ARM);
                continue;
            }
            if (KItem.MECHANICAL_ARM.matches(p.getInventory().getItemInMainHand()) && pendingWorld.get(id) == p.getWorld()) {
                draw(p, pending.getOrDefault(id, List.of()));
            }
            MechanicalArm shown = flashArm.get(id);
            if (shown != null) {
                if (now > flashUntil.getOrDefault(id, 0) || !shown.isRegistered() || !shown.world().equals(p.getWorld())) {
                    flashArm.remove(id);
                    flashUntil.remove(id);
                } else {
                    draw(p, shown.targets());
                }
            }
        }
    }

    private static void draw(Player p, List<Target> targets) {
        for (Target t : targets) {
            if (p.getLocation().distanceSquared(new org.bukkit.Location(p.getWorld(), t.x(), t.y(), t.z())) > 48 * 48) continue;
            GlueListener.outline(p, t.x() + 0.04, t.y() + 0.04, t.z() + 0.04, t.x() + 0.96, t.y() + 0.96, t.z() + 0.96,
                    t.input() ? IN : OUT);
        }
    }

    private static void box(Player p, Block b, Particle.DustOptions dust) {
        GlueListener.outline(p, b.getX(), b.getY(), b.getZ(), b.getX() + 1, b.getY() + 1, b.getZ() + 1, dust);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        pending.remove(id);
        pendingWorld.remove(id);
        editing.remove(id);
        flashArm.remove(id);
        flashUntil.remove(id);
        lastClick.remove(id);
        lastSaid.remove(id);
    }
}
