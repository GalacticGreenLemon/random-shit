package dev.kinetic.machine;

import org.bukkit.inventory.ItemStack;

/** A machine that funnels and Mechanical Arms can take finished items out of. */
public interface ItemSource {
    /** Takes up to {@code max} items of one kind, or returns null if there's nothing to take. */
    ItemStack extract(int max);

    /** Puts back what {@link #extract} gave out but couldn't be delivered. */
    void restore(ItemStack stack);

    /** A copy of what {@link #extract} would give out next, without taking it, or null. */
    default ItemStack peek() {
        ItemStack s = extract(64);
        if (s == null) return null;
        restore(s.clone());
        return s;
    }
}
