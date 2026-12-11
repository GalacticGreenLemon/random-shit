package dev.kinetic.machine.impl;

import dev.kinetic.item.Processing;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Link;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.ItemMoves;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import dev.kinetic.util.Text;
import org.bukkit.Axis;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One of a pair of big stone wheels with a one-block gap between them. The
 * pair turn each other (in opposite directions), so only one needs power.
 * Items dropped into the gap, or onto either wheel, are pulled in and
 * crushed; the results fall out underneath. Mobs in the gap get hurt.
 */
public class CrushingWheel extends Machine {
    /** Items it has crushed: they're left alone if they land back in the gap. */
    public static final String CRUSHED_TAG = "kinetic_crushed";
    /** RPM-ticks of work per item, plus a fixed amount per stack. */
    private static final double PER_ITEM = 32 * 3;
    private static final double PER_STACK = 32 * 8;

    /** Items held in the gap, with how much work has gone into each. */
    private final Map<Item, Double> crushing = new LinkedHashMap<>();

    public CrushingWheel(MachineManager manager, Pos pos) {
        super(manager, MachineType.CRUSHING_WHEEL, pos);
        axis = Axis.X;
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return Orient.axisOf(face) == axis;
    }

    @Override
    public double impactPerRpm() {
        return 6;
    }

    /** The horizontal way across the wheel, towards where a partner would be. */
    private BlockFace across() {
        return Orient.positiveFace(Orient.horizontalPerpendicular(axis));
    }

    private CrushingWheel partner(BlockFace dir) {
        return manager.at(pos.rel(dir, 2)) instanceof CrushingWheel w && w.axis == axis ? w : null;
    }

    /** Wheels two apart drive each other, turning opposite ways like meshing gears. */
    @Override
    public List<Link> extraLinks() {
        List<Link> links = new ArrayList<>(2);
        for (BlockFace dir : new BlockFace[]{across(), across().getOppositeFace()}) {
            CrushingWheel w = partner(dir);
            if (w != null) links.add(new Link(w, -1));
        }
        return links;
    }

    private Block gap() {
        return block().getRelative(across());
    }

    private static boolean clear(Block b) {
        return b.isPassable() && !dev.kinetic.machine.MachineType.Shape.isMachineBlock(b.getType());
    }

    // ------------------------------------------------------------------ crushing

    @Override
    public void tick(long tick) {
        // Each gap is run by the wheel on its negative side.
        boolean working = speed != 0 && partner(across()) != null && clear(gap());
        if (!working) {
            if (!crushing.isEmpty()) releaseAll();
            return;
        }
        Block gap = gap();
        if (tick % 2 == 0) collect(gap);
        if (tick % 10 == 0) hurt(gap);
        if (crushing.isEmpty()) return;

        Location centre = gap.getLocation().add(0.5, 0.35, 0.5);
        double work = Math.abs(speed);
        var it = crushing.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Item, Double> e = it.next();
            Item item = e.getKey();
            if (!item.isValid()) {
                it.remove();
                continue;
            }
            ItemStack stack = item.getItemStack();
            double done = e.getValue() + work;
            if (tick % 3 == 0) world().spawnParticle(Particle.ITEM, centre, 4, 0.2, 0.15, 0.2, 0.08, stack);
            if (done < PER_STACK + PER_ITEM * stack.getAmount()) {
                e.setValue(done);
                continue;
            }
            it.remove();
            manager.release(item);
            item.remove();
            List<Processing.Output> recipe = Processing.crush(stack);
            List<ItemStack> results = recipe != null ? Processing.roll(recipe, stack.getAmount()) : List.of(stack);
            for (ItemStack out : results) emit(gap, out);
        }
        if (tick % 12 == 0) world().playSound(centre, Sound.BLOCK_GRINDSTONE_USE, 0.35f, 0.5f);
    }

    /** Pulls loose items from the gap and the tops of both wheels into the gap. */
    private void collect(Block gap) {
        Block far = gap.getRelative(across());
        BoundingBox box = BoundingBox.of(block(), far).expand(0, 0, 0, 0, 1.2, 0);
        Location hold = gap.getLocation().add(0.5, 0.3, 0.5);
        for (Entity e : world().getNearbyEntities(box, x -> x instanceof Item)) {
            Item item = (Item) e;
            if (crushing.containsKey(item) || item.getScoreboardTags().contains(CRUSHED_TAG) || manager.isHeld(item)) continue;
            if (Processing.crush(item.getItemStack()) == null) {
                // Nothing to crush: let it fall through.
                item.addScoreboardTag(CRUSHED_TAG);
                item.teleport(gap.getLocation().add(0.5, 0.2, 0.5));
                continue;
            }
            item.teleport(hold);
            item.setVelocity(new Vector());
            item.setGravity(false);
            item.setPickupDelay(40);
            manager.hold(item);
            crushing.put(item, 0.0);
        }
    }

    private void hurt(Block gap) {
        BoundingBox box = BoundingBox.of(gap).expand(-0.1, 0, -0.1, -0.1, 0.4, -0.1);
        for (Entity e : world().getNearbyEntities(box, x -> x instanceof LivingEntity)) {
            if (e instanceof Player p && (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR)) continue;
            ((LivingEntity) e).damage(Math.min(8, 2 + Math.abs(speed) / 32));
            world().spawnParticle(Particle.BLOCK, e.getLocation().add(0, 0.5, 0), 8, 0.2, 0.2, 0.2,
                    org.bukkit.Material.REDSTONE_BLOCK.createBlockData());
        }
    }

    /** Sends a finished stack out under the gap: into what's below, onto a belt, or falling free. */
    private void emit(Block gap, ItemStack stack) {
        Block below = gap.getRelative(BlockFace.DOWN);
        Machine m = manager.at(below);
        if (!(m instanceof Conveyor) && ItemMoves.canReceive(manager, below)) {
            stack = ItemMoves.insert(manager, below, stack);
            if (stack == null) return;
        }
        Location at;
        if (m instanceof Conveyor) at = below.getLocation().add(0.5, Conveyor.SURFACE + 0.05, 0.5);
        else if (clear(below)) at = gap.getLocation().add(0.5, -0.3, 0.5);
        else at = gap.getLocation().add(0.5, 0.1, 0.5);
        Item out = ItemMoves.drop(at, stack);
        out.addScoreboardTag(CRUSHED_TAG);
        out.setVelocity(new Vector(0, -0.1, 0));
    }

    private void releaseAll() {
        for (Item item : crushing.keySet()) {
            if (!item.isValid()) continue;
            item.setGravity(true);
            manager.release(item);
        }
        crushing.clear();
    }

    @Override
    public void onRemoved() {
        releaseAll();
    }

    // ------------------------------------------------------------------ visuals

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("crushing_wheel", Orient.alongAxis(axis), true));
    }

    @Override
    public String detail() {
        CrushingWheel next = partner(across());
        CrushingWheel prev = partner(across().getOppositeFace());
        if (next == null && prev == null) return "Needs a second wheel two blocks away, across a gap";
        if (next != null && !clear(gap()) || next == null && !clear(block().getRelative(across().getOppositeFace()))) {
            return "The gap between the wheels is blocked";
        }
        CrushingWheel owner = next != null ? this : prev;
        if (!owner.crushing.isEmpty()) {
            Item first = owner.crushing.keySet().iterator().next();
            if (first.isValid()) return "Crushing " + first.getItemStack().getAmount() + "x " + Text.itemName(first.getItemStack());
        }
        return "Drop items between the wheels";
    }
}
