package dev.kinetic.util;

import dev.kinetic.machine.ItemAcceptor;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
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

    /**
     * Hands a finished item on from a machine: into a neighbouring container
     * or machine, else onto a neighbouring belt, else onto free ground beside
     * it, else on top.
     */
    public static void output(MachineManager manager, Block self, ItemStack stack) {
        for (BlockFace f : Orient.HORIZONTAL) {
            Block b = self.getRelative(f);
            if (!canReceive(manager, b)) continue;
            stack = insert(manager, b, stack);
            if (stack == null) return;
        }
        for (BlockFace f : Orient.HORIZONTAL) {
            if (manager.at(self.getRelative(f)) instanceof dev.kinetic.machine.impl.Conveyor) {
                drop(self.getRelative(f).getLocation().add(0.5, dev.kinetic.machine.impl.Conveyor.SURFACE + 0.05, 0.5), stack);
                return;
            }
        }
        for (BlockFace f : Orient.HORIZONTAL) {
            Block b = self.getRelative(f);
            if (b.isPassable() && !b.isLiquid() && manager.at(b) == null) {
                drop(b.getLocation().add(0.5, 0.2, 0.5), stack);
                return;
            }
        }
        drop(self.getLocation().add(0.5, 1.1, 0.5), stack);
    }

    public static Item drop(Location at, ItemStack stack) {
        return at.getWorld().dropItem(at, stack, item -> item.setVelocity(new Vector()));
    }
}
