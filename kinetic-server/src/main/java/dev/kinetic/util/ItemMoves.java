package dev.kinetic.util;

import dev.kinetic.machine.ItemAcceptor;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.Map;

public final class ItemMoves {
    private ItemMoves() {
    }

    /** Whether {@link #insert} could put anything into this block. */
    public static boolean canReceive(MachineManager manager, Block target) {
        Machine m = manager.at(target);
        if (m != null) return m instanceof ItemAcceptor;
        return target.getState(false) instanceof Container;
    }

    /** Puts a stack into a machine or container. Returns what didn't fit, or null. */
    public static ItemStack insert(MachineManager manager, Block target, ItemStack stack) {
        Machine m = manager.at(target);
        if (m instanceof ItemAcceptor acceptor) return acceptor.accept(stack);
        if (m != null) return stack;
        if (target.getState(false) instanceof Container container) {
            Map<Integer, ItemStack> left = container.getInventory().addItem(stack);
            return left.isEmpty() ? null : left.values().iterator().next();
        }
        return stack;
    }

    public static Item drop(Location at, ItemStack stack) {
        return at.getWorld().dropItem(at, stack, item -> item.setVelocity(new Vector()));
    }
}
