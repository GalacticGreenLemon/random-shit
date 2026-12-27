package dev.kinetic.listener;

import dev.kinetic.item.KItem;
import dev.kinetic.machine.CogKind;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.machine.impl.Conveyor;
import dev.kinetic.machine.impl.CrushingWheel;
import dev.kinetic.machine.impl.Sail;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Text;
import org.bukkit.Axis;
import org.bukkit.util.Vector;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import io.papermc.paper.event.player.PlayerPickBlockEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.util.BoundingBox;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Placing, using, wrenching and creative-breaking machines. */
public final class MachineListener implements Listener {
    private final MachineManager manager;
    /** Machines with an axle straight through them: a shaft line passes through these. */
    private static final Set<MachineType> INLINE = EnumSet.of(MachineType.SHAFT, MachineType.COGWHEEL,
            MachineType.LARGE_COGWHEEL, MachineType.CLUTCH, MachineType.GEARSHIFT, MachineType.SPEEDOMETER,
            MachineType.STRESSOMETER, MachineType.WATER_WHEEL, MachineType.LARGE_WATER_WHEEL,
            MachineType.CRUSHING_WHEEL, MachineType.GANTRY_SHAFT);
    /** What the shaft helper places: things that sit on a shaft line. */
    private static final Set<MachineType> LINE_PIECES = EnumSet.of(MachineType.SHAFT, MachineType.COGWHEEL,
            MachineType.LARGE_COGWHEEL, MachineType.CLUTCH, MachineType.GEARSHIFT, MachineType.SPEEDOMETER,
            MachineType.STRESSOMETER, MachineType.GANTRY_SHAFT);
    /** Tick a player's main-hand click was handled, so the off-hand echo can be swallowed. */
    private final Map<UUID, Integer> handled = new HashMap<>();

    public MachineListener(MachineManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        if (dev.kinetic.item.Guide.is(e.getItem())) return; // reading about it (GuideListener)
        if (dev.kinetic.item.KItem.SUPER_GLUE.matches(e.getItem())) return; // gluing (GlueListener)
        if (ArmListener.consumed(e.getPlayer())) return; // marking an arm's targets (ArmListener)
        if (BeltListener.consumed(e.getPlayer())) return; // connecting a belt between shafts (BeltListener)
        Player p = e.getPlayer();
        Block clicked = e.getClickedBlock();
        Machine target = manager.at(clicked);
        int now = Bukkit.getCurrentTick();
        // One click can arrive as several events: the off-hand echo, and the
        // "use item" packet that follows a click the client thinks did nothing,
        // which Paper turns into a second click on whatever the player now looks
        // at (the machine that was just placed). Holding the button repeats
        // every 4 ticks, so anything sooner is the same click.
        Integer last = handled.get(p.getUniqueId());
        boolean echo = last != null && now - last <= 2;

        if (e.getHand() == EquipmentSlot.OFF_HAND) {
            if (echo) cancel(e);
            else if (target != null && KItem.of(e.getItem()) != null) cancel(e);
            return;
        }
        if (echo) {
            cancel(e);
            return;
        }

        ItemStack hand = e.getItem() == null ? ItemStack.empty() : e.getItem();
        KItem item = KItem.of(hand);
        boolean sneaking = p.isSneaking();

        if (target != null) {
            if (item == KItem.WRENCH) {
                cancel(e);
                handled.put(p.getUniqueId(), now);
                if (sneaking) pickUp(p, target);
                else if (target.rotate()) {
                    manager.reoriented(target);
                    p.playSound(target.center(), Sound.BLOCK_LEVER_CLICK, 0.6f, 1.4f);
                }
                p.swingMainHand();
                return;
            }
            boolean placingBlock = sneaking && hand.getType().isBlock() && !hand.isEmpty();
            if (!placingBlock && item == null && target.onUse(p, hand, sneaking)) {
                cancel(e);
                handled.put(p.getUniqueId(), now);
                p.swingMainHand();
                return;
            }
        }

        MachineType type = MachineType.of(item);
        if (type == null) return;
        if (!sneaking && target == null && clicked.getType().isInteractable()) return; // let chests etc. open
        cancel(e);
        handled.put(p.getUniqueId(), now);
        if (p.getGameMode() == GameMode.ADVENTURE || p.getGameMode() == GameMode.SPECTATOR) return;
        if (type == MachineType.INFINITE_MOTOR && !p.hasPermission("kinetic.admin")) {
            p.sendActionBar(Component.text("Only admins can place an Infinite Motor"));
            return;
        }
        place(p, type, clicked, e.getBlockFace(), hand, e.getClickedPosition());
    }

    private static void cancel(PlayerInteractEvent e) {
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        e.setCancelled(true);
    }

    /**
     * Directions along the axes other than {@code exclude} and {@code also},
     * best first: towards the edge of the face nearest where it was clicked.
     */
    private static List<BlockFace> towardsClick(Vector hit, Axis exclude, Axis also) {
        List<BlockFace> out = new ArrayList<>();
        for (Axis a : Axis.values()) {
            if (a == exclude || a == also) continue;
            out.add(Orient.positiveFace(a));
            out.add(Orient.positiveFace(a).getOppositeFace());
        }
        out.sort(Comparator.comparingDouble(f -> -(f.getModX() * (hit.getX() - 0.5)
                + f.getModY() * (hit.getY() - 0.5) + f.getModZ() * (hit.getZ() - 0.5))));
        return out;
    }

    /**
     * The way along {@code axis} the player means: towards the end of the
     * face they clicked, or the way they look when they clicked its middle.
     */
    private static BlockFace alongAxis(Axis axis, Vector hit, Player p) {
        BlockFace pos = Orient.positiveFace(axis);
        double d = (hit.getX() - 0.5) * pos.getModX() + (hit.getY() - 0.5) * pos.getModY() + (hit.getZ() - 0.5) * pos.getModZ();
        return towardsLook(pos, d, p);
    }

    /** {@code face} or its opposite: by the sign of {@code d}, or the player's look when it's near zero. */
    private static BlockFace towardsLook(BlockFace face, double d, Player p) {
        if (Math.abs(d) < 0.15) {
            Vector look = p.getLocation().getDirection();
            d = look.getX() * face.getModX() + look.getY() * face.getModY() + look.getZ() * face.getModZ();
        }
        return d >= 0 ? face : face.getOppositeFace();
    }

    /** The free block past the end of the shaft line through {@code from}, or null if something's in the way. */
    private Block lineEnd(Block from, BlockFace dir, Axis axis) {
        for (int i = 1; i <= 64; i++) {
            Block b = from.getRelative(dir, i);
            Machine m = manager.at(b);
            if (m != null) {
                if (m.axis() == axis && INLINE.contains(m.type())) continue;
                return null;
            }
            return b.isReplaceable() && !MachineType.Shape.isMachineBlock(b.getType()) ? b : null;
        }
        return null;
    }

    /** The free block past the end of the line of piston poles through {@code from}, or null. */
    private Block poleEnd(Block from, BlockFace dir, Axis axis) {
        for (int i = 1; i <= 64; i++) {
            Block b = from.getRelative(dir, i);
            Machine m = manager.at(b);
            if (m != null) {
                if (m instanceof dev.kinetic.machine.impl.PistonPole && m.axis() == axis) continue;
                return null;
            }
            return b.isReplaceable() && !MachineType.Shape.isMachineBlock(b.getType()) ? b : null;
        }
        return null;
    }

    /** The free block past the end of the belt through {@code from}, or null. */
    private Block beltEnd(Block from, BlockFace dir, BlockFace facing) {
        for (int i = 1; i <= 64; i++) {
            Block b = from.getRelative(dir, i);
            Machine m = manager.at(b);
            if (m != null) {
                if (m instanceof Conveyor c && c.facing() == facing) continue;
                return null;
            }
            return b.isReplaceable() && !MachineType.Shape.isMachineBlock(b.getType()) ? b : null;
        }
        return null;
    }

    /** The first of {@code options} that leaves a free spot, or null. */
    private static Block firstFree(Block from, List<BlockFace> options) {
        for (BlockFace f : options) {
            Block b = from.getRelative(f);
            if (b.isReplaceable() && !MachineType.Shape.isMachineBlock(b.getType())) return b;
        }
        return null;
    }

    private void place(Player p, MachineType type, Block clicked, BlockFace face, ItemStack hand, Vector hit) {
        Block target = clicked.isReplaceable() && manager.at(clicked) == null ? clicked : clicked.getRelative(face);
        Consumer<Machine> orient = null;
        Machine on = manager.at(clicked);
        Vector at = hit != null ? hit : new Vector(0.5, 0.5, 0.5);
        if (p.isSneaking()) on = null; // sneaking places plainly, without the helpers below
        if (type == MachineType.SAIL && on instanceof Sail sail) {
            // Sails grow across their own plane, like building a blade.
            BlockFace normal = sail.facing();
            Axis n = Orient.axisOf(normal);
            Block spot = Orient.axisOf(face) != n ? clicked.getRelative(face) : firstFree(clicked, towardsClick(at, n, n));
            if (spot == null) return;
            target = spot;
            orient = m -> m.setFacing(normal);
        } else if ((type == MachineType.COGWHEEL || type == MachineType.LARGE_COGWHEEL)
                && on != null && on.cogKind() != CogKind.NONE) {
            Axis a = on.axis();
            boolean placingLarge = type == MachineType.LARGE_COGWHEEL;
            boolean onLarge = on.cogKind() == CogKind.LARGE;
            boolean rim = Orient.axisOf(face) != a;
            if (placingLarge != onLarge) {
                // A small and a large cogwheel mesh diagonally: put it there.
                Block spot = null;
                for (BlockFace first : rim ? List.of(face) : towardsClick(at, a, a)) {
                    spot = firstFree(clicked.getRelative(first), towardsClick(at, a, Orient.axisOf(first)));
                    if (spot != null) break;
                }
                if (spot == null) return;
                target = spot;
                orient = m -> m.setAxis(a);
            } else if (rim) {
                // Same size on the rim: same axis so they mesh (large ones need a gap).
                target = placingLarge ? clicked.getRelative(face, 2) : clicked.getRelative(face);
                orient = m -> m.setAxis(a);
            }
        } else if (LINE_PIECES.contains(type) && on != null && INLINE.contains(on.type())
                && Orient.axisOf(face) != on.axis()
                && !(type.orient() == dev.kinetic.machine.OrientKind.AXIS_HORIZONTAL && on.axis() == Axis.Y)) {
            // Clicking the side of a shaft line continues the line at its end.
            Axis a = on.axis();
            Block spot = lineEnd(clicked, alongAxis(a, at, p), a);
            if (spot == null) {
                p.sendActionBar(Text.info("No room at the end of that shaft (sneak to place it here)"));
                return;
            }
            target = spot;
            orient = m -> m.setAxis(a);
        } else if (type == MachineType.PISTON_POLE && on instanceof dev.kinetic.machine.impl.PistonPole pole
                && Orient.axisOf(face) != pole.axis()) {
            // Clicking the side of a pole adds one to the end of the line.
            Axis a = pole.axis();
            Block spot = poleEnd(clicked, alongAxis(a, at, p), a);
            if (spot == null) {
                p.sendActionBar(Text.info("No room at the end of those poles (sneak to place it here)"));
                return;
            }
            target = spot;
            orient = m -> m.setAxis(a);
        } else if (type == MachineType.CONVEYOR && on instanceof Conveyor belt
                && (face == BlockFace.UP || Orient.axisOf(face) == Orient.axisOf(belt.facing()))) {
            // Clicking the top or an end of a belt makes it longer.
            if (belt.beltId() != 0) {
                p.sendActionBar(Text.info("This belt runs between two shafts: break it and connect a longer one"));
                return;
            }
            BlockFace f = belt.facing();
            BlockFace dir = face != BlockFace.UP ? face
                    : towardsLook(f, (at.getX() - 0.5) * f.getModX() + (at.getZ() - 0.5) * f.getModZ(), p);
            Block spot = beltEnd(clicked, dir, f);
            if (spot == null) {
                p.sendActionBar(Text.info("No room at the end of that belt (sneak to place it here)"));
                return;
            }
            target = spot;
            orient = m -> m.setFacing(f);
        } else if (type == MachineType.CRUSHING_WHEEL && on instanceof CrushingWheel
                && Orient.axisOf(face) != on.axis() && Orient.axisOf(face) != Axis.Y) {
            // The partner wheel goes across a one-block gap, on the same axis.
            Axis a = on.axis();
            target = clicked.getRelative(face, 2);
            orient = m -> m.setAxis(a);
        }
        if (!target.isReplaceable() || MachineType.Shape.isMachineBlock(target.getType())) return;
        if (target.getY() < target.getWorld().getMinHeight() || target.getY() >= target.getWorld().getMaxHeight()) return;
        BoundingBox box = BoundingBox.of(target);
        for (Entity ent : target.getWorld().getNearbyEntities(box, x -> x instanceof LivingEntity)) {
            if (ent instanceof Player pl && pl.getGameMode() == GameMode.SPECTATOR) continue;
            return; // someone is standing there
        }
        BlockState replaced = target.getState();
        BlockPlaceEvent check = new BlockPlaceEvent(target, replaced, clicked, hand, p, true, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(check);
        if (check.isCancelled() || !check.canBuild()) return;

        Machine m = manager.place(type, target, clicked.equals(target) ? BlockFace.UP : face, p, hand, orient);
        if (p.getGameMode() != GameMode.CREATIVE) p.getInventory().getItemInMainHand().subtract(1);
        target.getWorld().playSound(m.center(), type.particle().createBlockData().getSoundGroup().getPlaceSound(), 1f, 0.9f);
        p.swingMainHand();
    }

    private void pickUp(Player p, Machine m) {
        if (p.getGameMode() == GameMode.ADVENTURE) return;
        if (manager.checkBreak(m.block(), p).isCancelled()) return;
        manager.destroy(m);
        ItemStack drop = m.dropItem();
        if (p.getGameMode() != GameMode.CREATIVE || !p.getInventory().containsAtLeast(drop, 1)) {
            for (ItemStack left : p.getInventory().addItem(drop).values()) {
                p.getWorld().dropItem(p.getLocation(), left);
            }
        }
    }

    /**
     * A machine block broken the normal way: creative players breaking a
     * barrier, or anyone mining a half-height machine (a slab, which survival
     * players can mine). Swap the slab's own drop for the machine's item.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (manager.isSyntheticBreak()) return;
        Machine m = manager.at(e.getBlock());
        if (m == null) return;
        e.setDropItems(false);
        e.setExpToDrop(0);
        Location c = m.center();
        m.onRemoved();
        manager.remove(m);
        manager.markChunkDirty(m.pos());
        if (e.getPlayer().getGameMode() != GameMode.CREATIVE) c.getWorld().dropItemNaturally(c, m.dropItem());
    }

    /** Machines are fixtures: pistons don't push them, explosions and fire don't destroy them. */
    @EventHandler(ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        for (Block b : e.getBlocks()) if (manager.at(b) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        for (Block b : e.getBlocks()) if (manager.at(b) != null) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> manager.at(b) != null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> manager.at(b) != null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (manager.at(e.getBlock()) != null) e.setCancelled(true);
    }

    /** Don't let buckets waterlog the barrier underneath a machine. */
    @EventHandler(ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) {
        if (manager.at(e.getBlock()) != null || manager.at(e.getBlockClicked()) != null && e.getBlock().equals(e.getBlockClicked())) {
            e.setCancelled(true);
        }
    }

    /** Middle-click on a machine picks its item rather than a barrier. */
    @EventHandler(ignoreCancelled = true)
    public void onPick(PlayerPickBlockEvent e) {
        Machine m = manager.at(e.getBlock());
        if (m == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        KItem want = m.type().item();
        PlayerInventory inv = p.getInventory();
        for (int slot = 0; slot < 36; slot++) {
            if (!want.matches(inv.getItem(slot))) continue;
            if (slot < 9) {
                inv.setHeldItemSlot(slot);
            } else {
                ItemStack current = inv.getItemInMainHand();
                inv.setItemInMainHand(inv.getItem(slot));
                inv.setItem(slot, current);
            }
            return;
        }
        if (p.getGameMode() == GameMode.CREATIVE) {
            if (inv.getItemInMainHand().isEmpty()) inv.setItemInMainHand(want.stack());
            else inv.addItem(want.stack());
        } else {
            p.sendActionBar(Text.info("You don't have a " + want.displayName()));
        }
    }
}
