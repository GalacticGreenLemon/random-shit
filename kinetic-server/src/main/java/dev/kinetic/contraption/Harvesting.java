package dev.kinetic.contraption;

import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

/**
 * What a moving harvester does to the plants it passes: ripe crops are picked
 * and replanted (one seed from the harvest goes back in the ground), berry
 * bushes are picked, tall stalks are cut above their bottom block, and melons
 * and pumpkins come off their stems.
 */
public final class Harvesting {
    private Harvesting() {
    }

    /** Harvests {@code b} if there's something ripe; drops go to {@code sink}. Returns whether it did. */
    public static boolean harvest(Block b, Consumer<ItemStack> sink) {
        Material m = b.getType();
        BlockData data = b.getBlockData();
        if (m == Material.SWEET_BERRY_BUSH && data instanceof Ageable age) {
            if (age.getAge() < 2) return false;
            int berries = age.getAge() == 3 ? 2 + (int) (Math.random() * 2) : 1 + (int) (Math.random() * 2);
            age.setAge(1);
            b.setBlockData(age);
            sink.accept(new ItemStack(Material.SWEET_BERRIES, berries));
            b.getWorld().playSound(b.getLocation().add(0.5, 0.5, 0.5), Sound.BLOCK_SWEET_BERRY_BUSH_PICK_BERRIES, 0.8f, 1f);
            return true;
        }
        if (m == Material.SUGAR_CANE || m == Material.CACTUS || m == Material.BAMBOO) {
            // Leave the bottom block so it grows back.
            Block bottom = b;
            while (bottom.getRelative(BlockFace.DOWN).getType() == m) bottom = bottom.getRelative(BlockFace.DOWN);
            Block from = bottom.equals(b) ? b.getRelative(BlockFace.UP) : b;
            if (from.getType() != m) return false;
            List<Block> column = new ArrayList<>();
            for (Block x = from; x.getType() == m; x = x.getRelative(BlockFace.UP)) column.add(x);
            for (int i = column.size() - 1; i >= 0; i--) take(column.get(i), null, sink);
            return true;
        }
        if (m == Material.MELON || m == Material.PUMPKIN) {
            take(b, null, sink);
            return true;
        }
        if (data instanceof Ageable age && crop(m)) {
            if (age.getAge() < age.getMaximumAge()) return false;
            Collection<ItemStack> drops = b.getDrops();
            Material seed = data.getPlacementMaterial();
            boolean replanted = false;
            for (ItemStack d : drops) {
                if (!replanted && d.getType() == seed) {
                    d.subtract(1);
                    replanted = true;
                }
                if (d.getAmount() > 0) sink.accept(d);
            }
            effects(b, data);
            age.setAge(0);
            b.setBlockData(age);
            return true;
        }
        return false;
    }

    /** Whether {@link #harvest} would do anything to {@code b}. */
    public static boolean ripe(Block b) {
        Material m = b.getType();
        BlockData data = b.getBlockData();
        if (m == Material.SWEET_BERRY_BUSH) return data instanceof Ageable age && age.getAge() >= 2;
        if (m == Material.SUGAR_CANE || m == Material.CACTUS || m == Material.BAMBOO) {
            return b.getRelative(BlockFace.UP).getType() == m || b.getRelative(BlockFace.DOWN).getType() == m;
        }
        if (m == Material.MELON || m == Material.PUMPKIN) return true;
        return data instanceof Ageable age && crop(m) && age.getAge() >= age.getMaximumAge();
    }

    private static boolean crop(Material m) {
        return m == Material.WHEAT || m == Material.CARROTS || m == Material.POTATOES || m == Material.BEETROOTS
                || m == Material.NETHER_WART || m == Material.COCOA;
    }

    /**
     * Breaks a block as if mined with {@code tool} (null: by hand), sending its
     * drops to {@code sink}, or dropping them as usual if {@code sink} is null.
     */
    public static void take(Block b, ItemStack tool, Consumer<ItemStack> sink) {
        if (sink == null) {
            if (tool == null) b.breakNaturally(true, true);
            else b.breakNaturally(tool, true, true);
            return;
        }
        BlockData data = b.getBlockData();
        Collection<ItemStack> drops = tool == null ? b.getDrops() : b.getDrops(tool);
        effects(b, data);
        b.setType(Material.AIR);
        for (ItemStack d : drops) sink.accept(d);
    }

    private static void effects(Block b, BlockData data) {
        var at = b.getLocation().add(0.5, 0.5, 0.5);
        b.getWorld().spawnParticle(Particle.BLOCK, at, 12, 0.25, 0.25, 0.25, data);
        b.getWorld().playSound(at, data.getSoundGroup().getBreakSound(), 0.7f, 1f);
    }
}
