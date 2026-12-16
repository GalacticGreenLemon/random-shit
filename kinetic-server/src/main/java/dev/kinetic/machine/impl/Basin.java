package dev.kinetic.machine.impl;

import dev.kinetic.item.Mixing;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.ItemAcceptor;
import dev.kinetic.machine.ItemSource;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.ItemMoves;
import dev.kinetic.util.Pos;
import dev.kinetic.util.Text;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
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
 * A tub that holds items for a Mechanical Mixer above it. Takes anything
 * dropped in, conveyed in or put in by hand; finished items go into a chest
 * or depot directly below, or wait for a funnel (or a hand) to take them.
 */
public class Basin extends Machine implements ItemAcceptor, ItemSource {
    private static final NamespacedKey INPUTS = new NamespacedKey("kinetic", "inputs");
    private static final NamespacedKey OUTPUTS = new NamespacedKey("kinetic", "outputs");
    /** Stacks each side holds. */
    private static final int SLOTS = 9;
    private static final int SHOWN = 4;

    private final List<ItemStack> inputs = new ArrayList<>();
    private final List<ItemStack> outputs = new ArrayList<>();
    private final List<DisplayPart> shownParts = new ArrayList<>();
    private int version;

    public Basin(MachineManager manager, Pos pos) {
        super(manager, MachineType.BASIN, pos);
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

    /** What's waiting to be mixed (live list: change it through {@link #mix}). */
    public List<ItemStack> inputs() {
        return inputs;
    }

    public boolean isEmpty() {
        return inputs.isEmpty() && outputs.isEmpty();
    }

    /**
     * Makes one batch of {@code r}: uses up its ingredients and stores the
     * result (and anything left over, like buckets). False if the inputs no
     * longer match or there's no room for the result.
     */
    public boolean mix(Mixing.Recipe r) {
        int[] used = Mixing.match(r, inputs);
        if (used == null) return false;
        List<ItemStack> made = new ArrayList<>();
        made.add(r.result().clone());
        for (int i = 0; i < used.length; i++) {
            for (int n = 0; n < used[i]; n++) {
                ItemStack left = Mixing.remainder(inputs.get(i));
                if (left != null) made.add(left);
            }
        }
        if (!fits(outputs, made)) return false;
        for (int i = used.length - 1; i >= 0; i--) {
            if (used[i] == 0) continue;
            ItemStack s = inputs.get(i);
            s.subtract(used[i]);
            if (s.getAmount() <= 0) inputs.remove(i);
        }
        for (ItemStack m : made) add(outputs, m);
        changed();
        return true;
    }

    private static boolean fits(List<ItemStack> into, List<ItemStack> stacks) {
        List<ItemStack> copy = new ArrayList<>();
        for (ItemStack s : into) copy.add(s.clone());
        for (ItemStack s : stacks) if (add(copy, s.clone()) != null) return false;
        return true;
    }

    /** Adds to a slot list; returns what didn't fit, or null. */
    private static ItemStack add(List<ItemStack> into, ItemStack stack) {
        for (ItemStack o : into) {
            if (!o.isSimilar(stack)) continue;
            int move = Math.min(o.getMaxStackSize() - o.getAmount(), stack.getAmount());
            o.add(move);
            stack.subtract(move);
            if (stack.getAmount() <= 0) return null;
        }
        while (stack.getAmount() > 0 && into.size() < SLOTS) {
            int n = Math.min(stack.getMaxStackSize(), stack.getAmount());
            into.add(stack.asQuantity(n));
            stack.subtract(n);
        }
        return stack.getAmount() <= 0 ? null : stack;
    }

    @Override
    public int room(ItemStack stack) {
        int space = (SLOTS - inputs.size()) * stack.getMaxStackSize();
        for (ItemStack o : inputs) if (o.isSimilar(stack)) space += Math.max(0, o.getMaxStackSize() - o.getAmount());
        return Math.min(space, stack.getAmount());
    }

    @Override
    public ItemStack accept(ItemStack stack) {
        ItemStack left = add(inputs, stack.clone());
        if (left == null || left.getAmount() != stack.getAmount()) changed();
        return left;
    }

    /** Finished items for a funnel (never the ingredients). */
    @Override
    public ItemStack extract(int max) {
        if (outputs.isEmpty()) return null;
        ItemStack first = outputs.getFirst();
        int n = Math.min(max, first.getAmount());
        ItemStack out = first.asQuantity(n);
        first.subtract(n);
        if (first.getAmount() <= 0) outputs.removeFirst();
        changed();
        return out;
    }

    @Override
    public void restore(ItemStack stack) {
        for (ItemStack o : outputs) {
            if (!o.isSimilar(stack) || o.getAmount() + stack.getAmount() > o.getMaxStackSize()) continue;
            o.add(stack.getAmount());
            changed();
            return;
        }
        outputs.addFirst(stack);
        changed();
    }

    /** Goes up every time the contents change, so a mixer knows when to look for a new recipe. */
    public int version() {
        return version;
    }

    private void changed() {
        version++;
        manager.markChunkDirty(pos);
        List<ItemStack> shown = shown();
        for (int i = 0; i < shownParts.size(); i++) shownParts.get(i).setItem(i < shown.size() ? shown.get(i) : null);
    }

    private List<ItemStack> shown() {
        List<ItemStack> all = new ArrayList<>(outputs);
        all.addAll(inputs);
        return all.size() > SHOWN ? all.subList(0, SHOWN) : all;
    }

    // ---------------------------------------------------------------- hands

    @Override
    public boolean onUse(Player player, ItemStack hand, boolean sneaking) {
        if (hand.isEmpty()) {
            if (isEmpty()) return false;
            List<ItemStack> all = new ArrayList<>(outputs);
            all.addAll(inputs);
            outputs.clear();
            inputs.clear();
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
        world().playSound(center(), Sound.ENTITY_ITEM_FRAME_ADD_ITEM, 0.6f, 0.8f);
        return true;
    }

    @Override
    public void tick(long tick) {
        if ((tick + pos.hashCode()) % 10 != 0) return;
        // Items dropped or thrown in.
        // The basin is half a block tall, so things thrown in land on its floor.
        BoundingBox box = new BoundingBox(pos.x(), pos.y() + 0.4, pos.z(), pos.x() + 1, pos.y() + 1.0, pos.z() + 1);
        for (Entity e : world().getNearbyEntities(box, e -> e instanceof Item)) {
            Item item = (Item) e;
            if (manager.isHeld(item) || item.getPickupDelay() > 30) continue;
            ItemStack left = accept(item.getItemStack());
            if (left == null) item.remove();
            else if (left.getAmount() != item.getItemStack().getAmount()) item.setItemStack(left);
        }
        // Finished items into a chest or depot underneath.
        if (outputs.isEmpty()) return;
        Block below = block().getRelative(BlockFace.DOWN);
        boolean receiver = manager.at(below) instanceof Depot || manager.at(below) == null && below.getState(false) instanceof Container;
        if (!receiver) return;
        ItemStack first = outputs.removeFirst();
        ItemStack left = ItemMoves.insert(manager, below, first);
        if (left != null) outputs.addFirst(left);
        changed();
    }

    @Override
    public void onRemoved() {
        for (ItemStack s : outputs) ItemMoves.drop(center(), s);
        for (ItemStack s : inputs) ItemMoves.drop(center(), s);
        outputs.clear();
        inputs.clear();
    }

    // -------------------------------------------------------------- visuals

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("basin", new Quaternionf(), false));
        shownParts.clear();
        List<ItemStack> shown = shown();
        float[][] spots = {{-0.18f, -0.17f, 0}, {0.17f, 0.15f, 40}, {0.16f, -0.18f, 100}, {-0.15f, 0.17f, 160}};
        for (int i = 0; i < SHOWN; i++) {
            float[] s = spots[i];
            // Lying on the floor of the tub, each at its own angle.
            DisplayPart p = DisplayPart.item(i < shown.size() ? shown.get(i) : null,
                            new Quaternionf().rotationY((float) Math.toRadians(s[2])).rotateX((float) Math.toRadians(-90)))
                    .scale(0.45f).offset(s[0], 0.03f + i * 0.015f, s[1]);
            shownParts.add(p);
            parts.add(p);
        }
    }

    // ---------------------------------------------------------- persistence

    @Override
    public void save(PersistentDataContainer data) {
        data.set(INPUTS, PersistentDataType.LIST.byteArrays(), bytes(inputs));
        data.set(OUTPUTS, PersistentDataType.LIST.byteArrays(), bytes(outputs));
    }

    private static List<byte[]> bytes(List<ItemStack> stacks) {
        List<byte[]> out = new ArrayList<>();
        for (ItemStack s : stacks) out.add(s.serializeAsBytes());
        return out;
    }

    @Override
    public void load(PersistentDataContainer data) {
        inputs.clear();
        outputs.clear();
        List<byte[]> in = data.get(INPUTS, PersistentDataType.LIST.byteArrays());
        if (in != null) for (byte[] b : in) inputs.add(ItemStack.deserializeBytes(b));
        List<byte[]> out = data.get(OUTPUTS, PersistentDataType.LIST.byteArrays());
        if (out != null) for (byte[] b : out) outputs.add(ItemStack.deserializeBytes(b));
    }

    @Override
    public String detail() {
        if (isEmpty()) return "Empty: drop, convey or right-click items in";
        int in = 0;
        int out = 0;
        for (ItemStack s : inputs) in += s.getAmount();
        for (ItemStack s : outputs) out += s.getAmount();
        String text = in + " items in";
        if (!inputs.isEmpty()) text += " (" + Text.itemName(inputs.getFirst()) + (inputs.size() > 1 ? ", ..." : "") + ")";
        if (out > 0) text += ", " + out + "x " + Text.itemName(outputs.getFirst()) + " made";
        return text;
    }
}
