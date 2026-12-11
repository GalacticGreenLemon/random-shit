package dev.kinetic.machine;

import org.bukkit.inventory.ItemStack;

/** A machine that can take items from a conveyor. */
public interface ItemAcceptor {
    /** Takes as much of {@code stack} as it can and returns what's left (or null). */
    ItemStack accept(ItemStack stack);
}
