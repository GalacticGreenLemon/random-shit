package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.ItemAcceptor;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.ItemMoves;
import dev.kinetic.util.Pos;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/**
 * A half-height stand that holds one stack of items. A press directly above
 * works on what it holds; the results stay on the depot until taken (by hand,
 * or by a funnel). Conveyors deliver into it, and items dropped on it land in it.
 */
public class Depot extends Machine implements ItemAcceptor {
    private static final NamespacedKey HELD = new NamespacedKey("kinetic", "held");
    private static final NamespacedKey OUTPUTS = new NamespacedKey("kinetic", "outputs");

    private ItemStack held;
    private final List<ItemStack> outputs = new ArrayList<>();
    private DisplayPart shownPart;

    public Depot(MachineManager manager, Pos pos) {
        super(manager, MachineType.DEPOT, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return false;
    }

    @Override
    public boolean isKinetic() {
        return false;
    }

    // ------------------------------------------------------------- contents

    /** What the depot is working on, or null. */
    public ItemStack held() {
        return held;
    }

    public boolean isEmpty() {
        return held == null && outputs.isEmpty();
    }

    /** Uses up {@code count} of the held stack and stores {@code results} on the depot. */
    public void process(int count, List<ItemStack> results) {
        if (held == null || held.getAmount() < count) return;
        held.subtract(count);
        if (held.getAmount() <= 0) held = null;
        for (ItemStack r : results) addOutput(r.clone());
        changed();
    }

    private void addOutput(ItemStack stack) {
        for (ItemStack o : outputs) {
            if (!o.isSimilar(stack)) continue;
            int move = Math.min(o.getMaxStackSize() - o.getAmount(), stack.getAmount());
            o.add(move);
            stack.subtract(move);
            if (stack.getAmount() <= 0) return;
        }
        while (stack.getAmount() > stack.getMaxStackSize()) {
            outputs.add(stack.asQuantity(stack.getMaxStackSize()));
            stack.subtract(stack.getMaxStackSize());
        }
        outputs.add(stack);
    }

    /**
     * Takes up to {@code max} items for a funnel: finished items first, then
     * the held stack unless a press above is going to work on it.
     */
    public ItemStack extract(int max, boolean includeHeld) {
        if (!outputs.isEmpty()) {
            ItemStack first = outputs.getFirst();
            int n = Math.min(max, first.getAmount());
            ItemStack out = first.asQuantity(n);
            first.subtract(n);
            if (first.getAmount() <= 0) outputs.removeFirst();
            changed();
            return out;
        }
        if (includeHeld && held != null) {
            int n = Math.min(max, held.getAmount());
            ItemStack out = held.asQuantity(n);
            held.subtract(n);
            if (held.getAmount() <= 0) held = null;
            changed();
            return out;
        }
        return null;
    }

    /** A copy of what {@link #extract} would give out next, or null. */
    public ItemStack peek(boolean includeHeld) {
        if (!outputs.isEmpty()) return outputs.getFirst().clone();
        return includeHeld && held != null ? held.clone() : null;
    }

    @Override
    public int room(ItemStack stack) {
        return outputs.isEmpty() ? ItemAcceptor.roomIn(held, stack) : 0;
    }

    @Override
    public ItemStack accept(ItemStack stack) {
        if (!outputs.isEmpty()) return stack; // take the finished items off first
        int space;
        if (held == null) space = stack.getMaxStackSize();
        else if (held.isSimilar(stack)) space = held.getMaxStackSize() - held.getAmount();
        else return stack;
        int take = Math.min(space, stack.getAmount());
        if (take <= 0) return stack;
        if (held == null) held = stack.asQuantity(take);
        else held.add(take);
        changed();
        return take == stack.getAmount() ? null : stack.asQuantity(stack.getAmount() - take);
    }

    private void changed() {
        manager.markChunkDirty(pos);
        if (shownPart != null) shownPart.setItem(shown());
    }

    private ItemStack shown() {
        if (held != null) return held;
        return outputs.isEmpty() ? null : outputs.getFirst();
    }

    // ---------------------------------------------------------------- hands

    @Override
    public boolean onUse(Player player, ItemStack hand, boolean sneaking) {
        if (hand.isEmpty()) {
            if (isEmpty()) return false;
            List<ItemStack> all = new ArrayList<>(outputs);
            if (held != null) all.add(held);
            outputs.clear();
            held = null;
            for (ItemStack s : all) {
                player.getInventory().addItem(s).values()
                        .forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
            }
            changed();
            player.playSound(center(), Sound.ENTITY_ITEM_PICKUP, 0.5f, 1.2f);
            return true;
        }
        ItemStack left = accept(hand.clone());
        int used = hand.getAmount() - (left == null ? 0 : left.getAmount());
        if (used <= 0) return false;
        if (player.getGameMode() != GameMode.CREATIVE) hand.subtract(used);
        world().playSound(center(), Sound.ENTITY_ITEM_FRAME_ADD_ITEM, 0.6f, 1.0f);
        return true;
    }

    @Override
    public void tick(long tick) {
        if ((tick + pos.hashCode()) % 10 != 0) return;
        // Items dropped or thrown onto the depot settle into it.
        BoundingBox box = new BoundingBox(pos.x(), pos.y() + 0.4, pos.z(), pos.x() + 1, pos.y() + 1.2, pos.z() + 1);
        for (Entity e : world().getNearbyEntities(box, e -> e instanceof Item)) {
            Item item = (Item) e;
            if (manager.isHeld(item) || item.getPickupDelay() > 30) continue;
            ItemStack left = accept(item.getItemStack());
            if (left == null) item.remove();
            else item.setItemStack(left);
        }
    }

    @Override
    public void onRemoved() {
        for (ItemStack s : outputs) ItemMoves.drop(center(), s);
        if (held != null) ItemMoves.drop(center(), held);
        outputs.clear();
        held = null;
    }

    // -------------------------------------------------------------- visuals

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("depot", new Quaternionf(), false));
        // Lying flat on the top, like an item on a table.
        shownPart = DisplayPart.item(shown(), new Quaternionf().rotationX((float) Math.toRadians(-90)))
                .scale(0.45f).offset(0, 0.03f, 0);
        parts.add(shownPart);
    }

    // ---------------------------------------------------------- persistence

    @Override
    public void save(PersistentDataContainer data) {
        if (held != null) data.set(HELD, PersistentDataType.BYTE_ARRAY, held.serializeAsBytes());
        if (!outputs.isEmpty()) {
            List<byte[]> list = new ArrayList<>();
            for (ItemStack s : outputs) list.add(s.serializeAsBytes());
            data.set(OUTPUTS, PersistentDataType.LIST.byteArrays(), list);
        }
    }

    @Override
    public void load(PersistentDataContainer data) {
        byte[] bytes = data.get(HELD, PersistentDataType.BYTE_ARRAY);
        held = bytes == null ? null : ItemStack.deserializeBytes(bytes);
        outputs.clear();
        List<byte[]> list = data.get(OUTPUTS, PersistentDataType.LIST.byteArrays());
        if (list != null) for (byte[] b : list) outputs.add(ItemStack.deserializeBytes(b));
    }

    @Override
    public String detail() {
        if (isEmpty()) return "Empty: right-click with items, or convey them in";
        ItemStack s = shown();
        int total = (held == null ? 0 : held.getAmount());
        for (ItemStack o : outputs) total += o.getAmount();
        return "Holding " + total + "x " + dev.kinetic.util.Text.itemName(s);
    }
}
