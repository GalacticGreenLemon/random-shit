package dev.kinetic.machine;

import org.bukkit.inventory.ItemStack;

/** A machine that can take items from a conveyor, a funnel or a Mechanical Arm. */
public interface ItemAcceptor {
    /** Takes as much of {@code stack} as it can and returns what's left (or null). */
    ItemStack accept(ItemStack stack);

    /**
     * How many of {@code stack} {@link #accept} would take right now, without
     * taking them. A Mechanical Arm only picks up what somewhere will take.
     */
    default int room(ItemStack stack) {
        return 0;
    }

    /** Room for {@code stack} in a slot holding {@code in} (null when empty), capped at the stack's size. */
    static int roomIn(ItemStack in, ItemStack stack) {
        int space;
        if (in == null || in.isEmpty()) space = stack.getMaxStackSize();
        else if (in.isSimilar(stack)) space = in.getMaxStackSize() - in.getAmount();
        else return 0;
        return Math.max(0, Math.min(space, stack.getAmount()));
    }
}
