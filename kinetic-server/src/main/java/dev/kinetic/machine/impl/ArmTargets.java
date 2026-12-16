package dev.kinetic.machine.impl;

import dev.kinetic.machine.ItemAcceptor;
import dev.kinetic.machine.ItemSource;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.util.ItemMoves;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.function.Predicate;

/**
 * What a Mechanical Arm can take items out of and put items into, and how:
 * chests and other containers, depots, basins, deployers, mills, saws, item
 * vaults and belts. Every check is a dry run, so an arm only picks something
 * up when it has somewhere to put it.
 */
public final class ArmTargets {
    private ArmTargets() {
    }

    /** Whether an arm can take items out of this block. */
    public static boolean canTakeFrom(MachineManager manager, Block b) {
        Machine m = manager.at(b);
        if (m != null) return m instanceof Depot || m instanceof ItemSource || m instanceof Conveyor;
        return b.getState(false) instanceof Container;
    }

    /** Whether an arm can put items into this block. */
    public static boolean canPutInto(MachineManager manager, Block b) {
        Machine m = manager.at(b);
        if (m != null) return m instanceof ItemAcceptor || m instanceof Conveyor;
        return b.getState(false) instanceof Container;
    }

    /** A copy of the first stack the block could give out that {@code wanted} accepts, or null. */
    public static ItemStack peek(MachineManager manager, Block b, Predicate<ItemStack> wanted) {
        Machine m = manager.at(b);
        if (m instanceof Depot depot) return ok(depot.peek(!pressAbove(manager, b)), wanted);
        if (m instanceof ItemVault vault) return vault.peek(wanted);
        if (m instanceof ItemSource source) return ok(source.peek(), wanted);
        if (m instanceof Conveyor) {
            for (Item item : itemsOn(manager, b)) {
                ItemStack s = item.getItemStack();
                if (wanted.test(s)) return s.clone();
            }
            return null;
        }
        if (m != null || !(b.getState(false) instanceof Container c)) return null;
        Inventory inv = c.getInventory();
        if (inv instanceof FurnaceInventory furnace) return ok(furnace.getResult(), wanted);
        for (ItemStack s : inv.getStorageContents()) {
            if (s != null && !s.isEmpty() && wanted.test(s)) return s.clone();
        }
        return null;
    }

    private static ItemStack ok(ItemStack s, Predicate<ItemStack> wanted) {
        return s != null && !s.isEmpty() && wanted.test(s) ? s.clone() : null;
    }

    /** Takes up to {@code max} items like {@code like} out of the block, or null if there are none. */
    public static ItemStack take(MachineManager manager, Block b, ItemStack like, int max) {
        if (max <= 0) return null;
        Machine m = manager.at(b);
        if (m instanceof Depot depot) {
            ItemStack next = depot.peek(!pressAbove(manager, b));
            return next != null && next.isSimilar(like) ? depot.extract(max, !pressAbove(manager, b)) : null;
        }
        if (m instanceof ItemVault vault) return vault.take(like, max);
        if (m instanceof ItemSource source) {
            ItemStack next = source.peek();
            return next != null && next.isSimilar(like) ? source.extract(max) : null;
        }
        if (m instanceof Conveyor) {
            for (Item item : itemsOn(manager, b)) {
                ItemStack s = item.getItemStack();
                if (!s.isSimilar(like)) continue;
                int n = Math.min(max, s.getAmount());
                ItemStack out = s.asQuantity(n);
                if (n >= s.getAmount()) item.remove();
                else item.setItemStack(s.asQuantity(s.getAmount() - n));
                return out;
            }
            return null;
        }
        if (m != null || !(b.getState(false) instanceof Container c)) return null;
        Inventory inv = c.getInventory();
        if (inv instanceof FurnaceInventory furnace) {
            ItemStack s = furnace.getResult();
            if (s == null || !s.isSimilar(like)) return null;
            int n = Math.min(max, s.getAmount());
            ItemStack out = s.asQuantity(n);
            furnace.setResult(n >= s.getAmount() ? null : s.asQuantity(s.getAmount() - n));
            return out;
        }
        ItemStack out = null;
        for (int i = 0; i < inv.getSize() && max > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (s == null || !s.isSimilar(like)) continue;
            int n = Math.min(max, s.getAmount());
            if (out == null) out = s.asQuantity(n);
            else out.add(n);
            max -= n;
            inv.setItem(i, n >= s.getAmount() ? null : s.asQuantity(s.getAmount() - n));
        }
        return out;
    }

    /** How many of {@code stack} the block would take right now. */
    public static int room(MachineManager manager, Block b, ItemStack stack) {
        Machine m = manager.at(b);
        if (m instanceof ItemAcceptor acceptor) return acceptor.room(stack);
        if (m instanceof Conveyor) return itemsOn(manager, b).isEmpty() ? stack.getAmount() : 0;
        if (m != null || !(b.getState(false) instanceof Container c)) return 0;
        Inventory inv = c.getInventory();
        if (inv instanceof FurnaceInventory furnace) {
            int slot = furnaceSlot(furnace, stack);
            return slot < 0 ? 0 : ItemAcceptor.roomIn(furnace.getItem(slot), stack);
        }
        if (c instanceof ShulkerBox && Tag.isShulkerBox(stack.getType())) return 0;
        int space = 0;
        ItemStack[] contents = inv.getStorageContents();
        for (ItemStack s : contents) {
            int max = Math.min(stack.getMaxStackSize(), inv.getMaxStackSize());
            if (s == null || s.isEmpty()) space += max;
            else if (s.isSimilar(stack)) space += Math.max(0, max - s.getAmount());
            if (space >= stack.getAmount()) return stack.getAmount();
        }
        return space;
    }

    /** Puts what fits of {@code stack} into the block; returns what's left, or null. */
    public static ItemStack put(MachineManager manager, Block b, ItemStack stack) {
        Machine m = manager.at(b);
        if (m instanceof Conveyor) {
            ItemMoves.drop(b.getLocation().add(0.5, Conveyor.SURFACE + 0.05, 0.5), stack);
            return null;
        }
        if (m != null) return ItemMoves.insert(manager, b, stack);
        if (!(b.getState(false) instanceof Container c)) return stack;
        Inventory inv = c.getInventory();
        if (inv instanceof FurnaceInventory furnace) {
            int slot = furnaceSlot(furnace, stack);
            if (slot < 0) return stack;
            int n = ItemAcceptor.roomIn(furnace.getItem(slot), stack);
            if (n <= 0) return stack;
            ItemStack in = furnace.getItem(slot);
            furnace.setItem(slot, in == null || in.isEmpty() ? stack.asQuantity(n) : in.asQuantity(in.getAmount() + n));
            return n >= stack.getAmount() ? null : stack.asQuantity(stack.getAmount() - n);
        }
        if (room(manager, b, stack) <= 0) return stack;
        return ItemMoves.insert(manager, b, stack);
    }

    /** Things to smelt go on top, fuel underneath; -1 if a furnace takes neither. */
    private static int furnaceSlot(FurnaceInventory furnace, ItemStack stack) {
        if (furnace.canSmelt(stack)) return 0;
        if (furnace.isFuel(stack)) return 1;
        return -1;
    }

    private static boolean pressAbove(MachineManager manager, Block b) {
        return manager.at(b.getRelative(BlockFace.UP)) instanceof Press;
    }

    private static java.util.List<Item> itemsOn(MachineManager manager, Block b) {
        BoundingBox box = new BoundingBox(b.getX(), b.getY() + Conveyor.SURFACE - 0.05, b.getZ(),
                b.getX() + 1, b.getY() + Conveyor.SURFACE + 0.6, b.getZ() + 1);
        java.util.List<Item> out = new java.util.ArrayList<>();
        for (Entity e : b.getWorld().getNearbyEntities(box, e -> e instanceof Item)) {
            if (!manager.isHeld(e) && e.isValid()) out.add((Item) e);
        }
        return out;
    }

    /** Where the claw goes to reach this block: the middle of its top (world coordinates). */
    public static Vector grabPoint(Block b) {
        BoundingBox box = b.getBoundingBox();
        if (box.getVolume() <= 0 || b.getType() == Material.AIR) return b.getLocation().add(0.5, 1, 0.5).toVector();
        return new Vector(box.getCenterX(), box.getMaxY(), box.getCenterZ());
    }

    /** Shulker boxes don't go inside shulker boxes. */
    private static final class Tag {
        static boolean isShulkerBox(Material m) {
            return org.bukkit.Tag.SHULKER_BOXES.isTagged(m);
        }
    }
}
