package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.ItemAcceptor;
import dev.kinetic.machine.ItemSource;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.ItemMoves;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/**
 * Sits on an inventory (chest, barrel, depot, mill...) with its mouth facing
 * away from it. Pulling: takes items out and puts them in front of it (into a
 * machine or container, onto a belt, or on the ground). Pushing: sucks up
 * items lying in front and puts them in. Right-click with an empty hand to
 * switch; a redstone signal pauses it. Needs no power.
 */
public class Funnel extends Machine {
    private static final NamespacedKey PUSH = new NamespacedKey("kinetic", "push");
    private static final int BATCH = 8;

    private boolean push;

    public Funnel(MachineManager manager, Pos pos) {
        super(manager, MachineType.FUNNEL, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return false;
    }

    @Override
    public boolean isKinetic() {
        return false;
    }

    private Block back() {
        return block().getRelative(facing.getOppositeFace());
    }

    private Block front() {
        return block().getRelative(facing);
    }

    @Override
    public boolean onUse(Player player, ItemStack hand, boolean sneaking) {
        if (!hand.getType().isAir()) return false;
        push = !push;
        manager.markChunkDirty(pos);
        spawnVisuals();
        world().playSound(center(), Sound.BLOCK_COPPER_TRAPDOOR_CLOSE, 0.6f, 1.3f);
        player.sendActionBar(Component.text(push ? "Funnel: putting items in" : "Funnel: taking items out", NamedTextColor.GRAY));
        return true;
    }

    @Override
    public void tick(long tick) {
        if ((tick + pos.hashCode()) % 8 != 0) return;
        if (block().isBlockIndirectlyPowered()) return;
        if (push) pushIn();
        else pullOut();
    }

    // ------------------------------------------------------------- pulling

    private void pullOut() {
        Block front = front();
        if (!ItemMoves.canReceive(manager, front) && !(manager.at(front) instanceof Conveyor) && !front.isPassable()) return;
        ItemStack taken = take(BATCH);
        if (taken == null) return;
        ItemStack left;
        if (manager.at(front) instanceof Conveyor) {
            ItemMoves.drop(front.getLocation().add(0.5, Conveyor.SURFACE + 0.05, 0.5), taken);
            left = null;
        } else if (ItemMoves.canReceive(manager, front)) {
            left = ItemMoves.insert(manager, front, taken);
        } else {
            Item item = ItemMoves.drop(center().add(Orient.vector(facing).multiply(0.65)), taken);
            item.setVelocity(Orient.vector(facing).multiply(0.08));
            left = null;
        }
        if (left != null) giveBack(left);
    }

    /** Up to {@code max} items of one kind out of what's behind. */
    private ItemStack take(int max) {
        Block back = back();
        Machine m = manager.at(back);
        if (m instanceof Depot depot) {
            boolean pressAbove = manager.at(back.getRelative(BlockFace.UP)) instanceof Press;
            return depot.extract(max, !pressAbove);
        }
        if (m instanceof ItemSource source) return source.extract(max);
        if (m != null) return null;
        if (!(back.getState(false) instanceof Container c)) return null;
        Inventory inv = c.getInventory();
        if (inv instanceof FurnaceInventory furnace) {
            // Only finished items come out of a furnace.
            ItemStack s = furnace.getResult();
            if (s == null || s.isEmpty()) return null;
            int n = Math.min(max, s.getAmount());
            ItemStack out = s.asQuantity(n);
            s.subtract(n);
            furnace.setResult(s.getAmount() <= 0 ? null : s);
            return out;
        }
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s == null || s.isEmpty()) continue;
            int n = Math.min(max, s.getAmount());
            ItemStack out = s.asQuantity(n);
            s.subtract(n);
            inv.setItem(i, s.getAmount() <= 0 ? null : s);
            return out;
        }
        return null;
    }

    private void giveBack(ItemStack stack) {
        if (manager.at(back()) instanceof ItemSource source) {
            source.restore(stack);
            return;
        }
        ItemStack left = ItemMoves.insert(manager, back(), stack);
        if (left != null) ItemMoves.drop(center(), left);
    }

    // ------------------------------------------------------------- pushing

    private void pushIn() {
        Block back = back();
        if (!ItemMoves.canReceive(manager, back)) return;
        Block front = front();
        BoundingBox box = BoundingBox.of(front).expand(0.1);
        for (Entity e : world().getNearbyEntities(box, e -> e instanceof Item)) {
            Item item = (Item) e;
            if (item.getPickupDelay() > 20 || manager.isHeld(item)) continue;
            ItemStack stack = item.getItemStack();
            ItemStack left = ItemMoves.insert(manager, back, stack);
            if (left == null) item.remove();
            else if (left.getAmount() != stack.getAmount()) item.setItemStack(left);
        }
    }

    // -------------------------------------------------------------- visuals

    @Override
    protected void createParts() {
        parts.add(new DisplayPart(push ? "funnel_push" : "funnel", Orient.facing(facing), false));
    }

    @Override
    public void save(PersistentDataContainer data) {
        data.set(PUSH, PersistentDataType.BOOLEAN, push);
    }

    @Override
    public void load(PersistentDataContainer data) {
        push = data.getOrDefault(PUSH, PersistentDataType.BOOLEAN, false);
    }

    @Override
    public String detail() {
        String mode = push ? "Putting items lying in front into what's behind" : "Taking items out of what's behind";
        return block().isBlockIndirectlyPowered() ? mode + " (paused by redstone)" : mode;
    }
}
