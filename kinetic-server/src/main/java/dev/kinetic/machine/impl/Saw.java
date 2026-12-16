package dev.kinetic.machine.impl;

import dev.kinetic.contraption.Harvesting;
import dev.kinetic.item.Processing;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.ItemAcceptor;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.ItemMoves;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import dev.kinetic.util.Text;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A spinning blade. Facing sideways (or down) it cuts what's in front: a log
 * that's part of a tree brings the whole tree down; bamboo, sugar cane and
 * cactus come down from the cut up. Facing up, it saws items dropped or
 * conveyed onto it: logs into planks (half again what a crafting table gives).
 */
public class Saw extends Machine implements ItemAcceptor {
    private static final NamespacedKey INPUT = new NamespacedKey("kinetic", "input");
    private static final ItemStack AXE = new ItemStack(Material.IRON_AXE);
    private static final int MAX_TREE = 256;

    private ItemStack input;
    private double progress;
    private Block target;
    private int lastStage = -1;

    public Saw(MachineManager manager, Pos pos) {
        super(manager, MachineType.SAW, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return face == facing.getOppositeFace();
    }

    @Override
    public double impactPerRpm() {
        return 4;
    }

    /** The blade turns across the facing, around the model's X axis. */
    @Override
    protected Vector3f spinAxis() {
        return Orient.facing(facing).transform(new Vector3f(1, 0, 0));
    }

    private boolean processing() {
        return facing == BlockFace.UP;
    }

    @Override
    protected void onSpeedChanged(double oldSpeed) {
        if (speed == 0) resetCut();
    }

    @Override
    public void tick(long tick) {
        if (processing()) {
            tickProcessing(tick);
            return;
        }
        if (speed == 0) return;
        Block front = block().getRelative(facing);
        if (tick % 10 == 0) hurtEntities(front);
        if (!cuttable(front)) {
            resetCut();
            return;
        }
        if (!front.equals(target)) {
            resetCut();
            target = front;
        }
        double required = Math.max(1, front.getType().getHardness()) * 20 * 32;
        progress += Math.abs(speed);
        if (tick % 6 == 0) world().playSound(front.getLocation().add(0.5, 0.5, 0.5), Sound.BLOCK_WOOD_HIT, 0.5f, 1.4f);
        if (progress >= required) {
            sendStage(front, -1);
            cut(front);
            target = null;
            progress = 0;
            lastStage = -1;
            return;
        }
        int stage = (int) (progress / required * 10);
        if (stage != lastStage) sendStage(front, stage);
        lastStage = stage;
    }

    // ------------------------------------------------------------- cutting

    static boolean stalk(Material m) {
        return m == Material.BAMBOO || m == Material.SUGAR_CANE || m == Material.CACTUS || m == Material.KELP_PLANT
                || m == Material.KELP;
    }

    private boolean cuttable(Block b) {
        if (manager.at(b) != null) return false;
        return cuttable(b.getType());
    }

    /** Whether a saw cuts this: wood, stalks, melons, pumpkins. */
    public static boolean cuttable(Material m) {
        return Tag.LOGS.isTagged(m) || stalk(m) || m == Material.MELON || m == Material.PUMPKIN
                || m == Material.MUSHROOM_STEM || Tag.WART_BLOCKS.isTagged(m);
    }

    /** Cuts {@code b}: a whole natural tree, a whole stalk, or just the block. */
    public static void cut(Block b) {
        cut(b, null);
    }

    /** Like {@link #cut(Block)}, with the drops going to {@code sink} (null: dropped as usual). */
    public static void cut(Block b, java.util.function.Consumer<ItemStack> sink) {
        Material m = b.getType();
        if (stalk(m)) {
            // From the top down, so nothing pops off as an item first.
            List<Block> column = new ArrayList<>();
            for (Block x = b; x.getType() == m || (m == Material.KELP_PLANT && x.getType() == Material.KELP); x = x.getRelative(BlockFace.UP)) {
                column.add(x);
            }
            for (int i = column.size() - 1; i >= 0; i--) Harvesting.take(column.get(i), AXE, sink);
            return;
        }
        if (Tag.LOGS.isTagged(m) || m == Material.MUSHROOM_STEM) {
            List<Block> tree = tree(b);
            if (tree != null) {
                for (int i = tree.size() - 1; i >= 0; i--) Harvesting.take(tree.get(i), AXE, sink);
                return;
            }
        }
        Harvesting.take(b, AXE, sink);
    }

    /**
     * The logs connected to {@code start} at or above it, if they look like a
     * tree (they touch natural leaves); null for a single cut otherwise, so
     * log cabins don't come down.
     */
    private static List<Block> tree(Block start) {
        Material kind = start.getType();
        List<Block> logs = new ArrayList<>();
        Set<Block> seen = new HashSet<>();
        Deque<Block> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        boolean leafy = false;
        while (!queue.isEmpty()) {
            Block b = queue.poll();
            logs.add(b);
            if (logs.size() > MAX_TREE) return null;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        Block n = b.getRelative(dx, dy, dz);
                        if (n.getY() < start.getY() || !seen.add(n)) continue;
                        Material t = n.getType();
                        if (t == kind || Tag.LOGS.isTagged(t) && Tag.LOGS.isTagged(kind)) {
                            queue.add(n);
                        } else if (n.getBlockData() instanceof Leaves leaves && !leaves.isPersistent()
                                || Tag.WART_BLOCKS.isTagged(t) || t == Material.SHROOMLIGHT
                                || t == Material.RED_MUSHROOM_BLOCK || t == Material.BROWN_MUSHROOM_BLOCK) {
                            leafy = true;
                        }
                    }
                }
            }
        }
        return leafy ? logs : null;
    }

    private void hurtEntities(Block front) {
        for (Entity e : world().getNearbyEntities(BoundingBox.of(front), e -> e instanceof LivingEntity)) {
            if (e instanceof Player p && p.getGameMode().isInvulnerable()) continue;
            ((LivingEntity) e).damage(3.0);
        }
    }

    private void sendStage(Block b, int stage) {
        float p = stage < 0 ? 0 : Math.min(0.99f, (stage + 1) / 10f);
        int sourceId = -(3000 + (pos.hashCode() & 0xFFFFF));
        for (Player viewer : world().getPlayers()) {
            if (viewer.getLocation().distanceSquared(b.getLocation()) < 64 * 64) viewer.sendBlockDamage(b.getLocation(), p, sourceId);
        }
    }

    private void resetCut() {
        if (target != null && lastStage >= 0) sendStage(target, -1);
        target = null;
        lastStage = -1;
        if (!processing()) progress = 0;
    }

    // ---------------------------------------------------------- processing

    private void tickProcessing(long tick) {
        if (tick % 10 == 0) collect();
        if (speed == 0 || input == null) return;
        Processing.SawRecipe recipe = Processing.saw(input);
        if (recipe == null) {
            ItemMoves.output(manager, block(), input);
            input = null;
            return;
        }
        progress += Math.abs(speed);
        Location top = center().add(0, 0.6, 0);
        if (tick % 3 == 0) world().spawnParticle(Particle.ITEM, top, 3, 0.2, 0.05, 0.2, 0.05, input);
        if (tick % 10 == 0) world().playSound(top, Sound.BLOCK_WOOD_HIT, 0.3f, 1.8f);
        if (progress >= 20 * 32) {
            progress = 0;
            ItemMoves.output(manager, block(), recipe.result().clone());
            input.subtract(1);
            if (input.getAmount() <= 0) input = null;
            manager.markChunkDirty(pos);
        }
    }

    private void collect() {
        BoundingBox box = new BoundingBox(pos.x(), pos.y() + 1, pos.z(), pos.x() + 1, pos.y() + 1.8, pos.z() + 1);
        for (Entity e : world().getNearbyEntities(box, e -> e instanceof Item)) {
            Item item = (Item) e;
            ItemStack left = accept(item.getItemStack());
            if (left == null) item.remove();
            else item.setItemStack(left);
        }
    }

    @Override
    public int room(ItemStack stack) {
        return !processing() || Processing.saw(stack) == null ? 0 : ItemAcceptor.roomIn(input, stack);
    }

    @Override
    public ItemStack accept(ItemStack stack) {
        if (!processing() || Processing.saw(stack) == null) return stack;
        int space;
        if (input == null) space = stack.getMaxStackSize();
        else if (input.isSimilar(stack)) space = input.getMaxStackSize() - input.getAmount();
        else return stack;
        int take = Math.min(space, stack.getAmount());
        if (take <= 0) return stack;
        if (input == null) input = stack.asQuantity(take);
        else input.add(take);
        manager.markChunkDirty(pos);
        return take == stack.getAmount() ? null : stack.asQuantity(stack.getAmount() - take);
    }

    @Override
    public void onRemoved() {
        resetCut();
        if (input != null) ItemMoves.drop(center(), input);
        input = null;
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("saw_body", Orient.facing(facing), false));
        parts.add(new DisplayPart("saw_blade", Orient.facing(facing), true));
    }

    @Override
    public void save(PersistentDataContainer data) {
        if (input != null) data.set(INPUT, PersistentDataType.BYTE_ARRAY, input.serializeAsBytes());
    }

    @Override
    public void load(PersistentDataContainer data) {
        byte[] bytes = data.get(INPUT, PersistentDataType.BYTE_ARRAY);
        if (bytes != null) input = ItemStack.deserializeBytes(bytes);
    }

    @Override
    public String detail() {
        if (!processing()) return "Cuts trees, bamboo, sugar cane and cactus in front of it";
        return input == null ? "Drop logs on top to saw them into planks" : "Sawing " + input.getAmount() + "x " + Text.itemName(input);
    }
}
