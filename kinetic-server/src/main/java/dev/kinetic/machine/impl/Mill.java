package dev.kinetic.machine.impl;

import dev.kinetic.item.Processing;
import dev.kinetic.machine.CogKind;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.ItemAcceptor;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.ItemMoves;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Axis;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.joml.Quaternionf;

/** Grinds items dropped (or conveyed) onto it. Output goes to a neighbouring container, mill or conveyor. */
public class Mill extends Machine implements ItemAcceptor {
    private static final NamespacedKey INPUT = new NamespacedKey("kinetic", "input");
    private static final NamespacedKey PROGRESS = new NamespacedKey("kinetic", "progress");

    private ItemStack input;
    private double progress;

    public Mill(MachineManager manager, Pos pos) {
        super(manager, MachineType.MILL, pos);
        axis = Axis.Y;
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return face == BlockFace.DOWN;
    }

    @Override
    public CogKind cogKind() {
        return CogKind.SMALL;
    }

    @Override
    public double impactPerRpm() {
        return 4;
    }

    @Override
    public void tick(long tick) {
        if (tick % 10 == 0) collect();
        if (speed == 0 || input == null) return;
        Processing.MillRecipe recipe = Processing.mill(input);
        if (recipe == null) {
            output(input);
            input = null;
            return;
        }
        progress += Math.abs(speed);
        Location top = center().add(0, 0.55, 0);
        if (tick % 4 == 0) world().spawnParticle(Particle.ITEM, top, 3, 0.25, 0.05, 0.25, 0.04, input);
        if (tick % 14 == 0) world().playSound(top, Sound.BLOCK_GRINDSTONE_USE, 0.2f, 0.7f);
        if (progress >= recipe.ticksAt32Rpm() * 32.0) {
            progress = 0;
            for (ItemStack out : Processing.roll(recipe.outputs(), 1)) output(out);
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
    public ItemStack accept(ItemStack stack) {
        if (Processing.mill(stack) == null) return stack;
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

    private void output(ItemStack stack) {
        Block self = block();
        for (BlockFace f : Orient.HORIZONTAL) {
            Block b = self.getRelative(f);
            if (!ItemMoves.canReceive(manager, b)) continue;
            stack = ItemMoves.insert(manager, b, stack);
            if (stack == null) return;
        }
        for (BlockFace f : Orient.HORIZONTAL) {
            if (manager.at(self.getRelative(f)) instanceof Conveyor) {
                ItemMoves.drop(self.getRelative(f).getLocation().add(0.5, Conveyor.SURFACE + 0.05, 0.5), stack);
                return;
            }
        }
        for (BlockFace f : Orient.HORIZONTAL) {
            Block b = self.getRelative(f);
            if (b.isPassable() && !b.isLiquid() && manager.at(b) == null) {
                ItemMoves.drop(b.getLocation().add(0.5, 0.2, 0.5), stack);
                return;
            }
        }
        ItemMoves.drop(center().add(0, 0.6, 0), stack);
    }

    @Override
    public void onRemoved() {
        if (input != null) ItemMoves.drop(center(), input);
        input = null;
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("mill_base", new Quaternionf(), false));
        parts.add(new DisplayPart("mill_stone", new Quaternionf(), true));
    }

    @Override
    public void save(PersistentDataContainer data) {
        if (input != null) data.set(INPUT, PersistentDataType.BYTE_ARRAY, input.serializeAsBytes());
        data.set(PROGRESS, PersistentDataType.DOUBLE, progress);
    }

    @Override
    public void load(PersistentDataContainer data) {
        byte[] bytes = data.get(INPUT, PersistentDataType.BYTE_ARRAY);
        if (bytes != null) input = ItemStack.deserializeBytes(bytes);
        progress = data.getOrDefault(PROGRESS, PersistentDataType.DOUBLE, 0.0);
    }

    @Override
    public String detail() {
        return input == null ? "Empty" : "Grinding " + input.getAmount() + "x " + dev.kinetic.util.Text.itemName(input);
    }
}
