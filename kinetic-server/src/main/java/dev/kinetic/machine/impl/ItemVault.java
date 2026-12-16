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
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Hopper;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.joml.Quaternionf;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * A block of storage. Vault blocks next to each other join into one vault:
 * items go into the first block with room and come out of the first block
 * that has them. Funnels, belts, Mechanical Arms and hoppers use it, and
 * right-clicking opens it, a page per block. Needs no power.
 */
public class ItemVault extends Machine implements ItemAcceptor, ItemSource, InventoryHolder {
    /** Stacks each block holds. */
    public static final int SLOTS = 27;
    /** The most blocks that join into one vault. */
    public static final int MAX_BLOCKS = 64;
    private static final NamespacedKey ITEMS = new NamespacedKey("kinetic", "vault_items");
    private static final NamespacedKey NAV = new NamespacedKey("kinetic", "vault_nav");
    /** Neighbour bits for picking the model: which sides join another vault block. */
    private static final BlockFace[] MASK_ORDER = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH,
            BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST};

    private Inventory inv;
    private DisplayPart body;
    private int mask = -1;

    public ItemVault(MachineManager manager, Pos pos) {
        super(manager, MachineType.ITEM_VAULT, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return false;
    }

    @Override
    public boolean isKinetic() {
        return false;
    }

    // ------------------------------------------------------------- storage

    /** This block's own storage, with a row of page buttons under it. */
    @Override
    public Inventory getInventory() {
        if (inv == null) inv = Bukkit.createInventory(this, SLOTS + 9, Component.text("Item Vault"));
        return inv;
    }

    /** Every block of the vault this one is part of, in a fixed order (bottom up). */
    public List<ItemVault> group() {
        List<ItemVault> out = new ArrayList<>();
        Set<Pos> seen = new HashSet<>();
        Deque<ItemVault> queue = new ArrayDeque<>();
        queue.add(this);
        seen.add(pos);
        while (!queue.isEmpty() && out.size() < MAX_BLOCKS) {
            ItemVault v = queue.poll();
            out.add(v);
            for (BlockFace f : Orient.SIX) {
                Pos p = v.pos.rel(f);
                if (seen.contains(p)) continue;
                if (manager.at(p) instanceof ItemVault n) {
                    seen.add(p);
                    queue.add(n);
                }
            }
        }
        out.sort(Comparator.comparingInt((ItemVault v) -> v.pos.y()).thenComparingInt(v -> v.pos.x())
                .thenComparingInt(v -> v.pos.z()));
        return out;
    }

    private ItemStack slot(int i) {
        ItemStack s = getInventory().getItem(i);
        return s == null || s.isEmpty() ? null : s;
    }

    @Override
    public int room(ItemStack stack) {
        int space = 0;
        for (ItemVault v : group()) {
            for (int i = 0; i < SLOTS; i++) {
                space += ItemAcceptor.roomIn(v.slot(i), stack.asQuantity(stack.getMaxStackSize()));
                if (space >= stack.getAmount()) return stack.getAmount();
            }
        }
        return space;
    }

    @Override
    public ItemStack accept(ItemStack stack) {
        ItemStack left = stack.clone();
        List<ItemVault> group = group();
        // Top up stacks of the same item first, then fill empty slots.
        for (int pass = 0; pass < 2 && left.getAmount() > 0; pass++) {
            for (ItemVault v : group) {
                Inventory in = v.getInventory();
                for (int i = 0; i < SLOTS && left.getAmount() > 0; i++) {
                    ItemStack s = v.slot(i);
                    if ((pass == 0) != (s != null)) continue;
                    int n = ItemAcceptor.roomIn(s, left);
                    if (n <= 0) continue;
                    in.setItem(i, s == null ? left.asQuantity(n) : s.asQuantity(s.getAmount() + n));
                    left.subtract(n);
                }
            }
        }
        if (left.getAmount() != stack.getAmount()) for (ItemVault v : group) manager.markChunkDirty(v.pos);
        return left.getAmount() <= 0 ? null : left;
    }

    /** A copy of the first stack in the vault that {@code wanted} accepts, or null. */
    public ItemStack peek(Predicate<ItemStack> wanted) {
        for (ItemVault v : group()) {
            for (int i = 0; i < SLOTS; i++) {
                ItemStack s = v.slot(i);
                if (s != null && wanted.test(s)) return s.clone();
            }
        }
        return null;
    }

    @Override
    public ItemStack peek() {
        return peek(s -> true);
    }

    /** Takes up to {@code max} items like {@code like}, from the first slots that have them. */
    public ItemStack take(ItemStack like, int max) {
        ItemStack out = null;
        for (ItemVault v : group()) {
            for (int i = 0; i < SLOTS && max > 0; i++) {
                ItemStack s = v.slot(i);
                if (s == null || !s.isSimilar(like)) continue;
                int n = Math.min(max, s.getAmount());
                if (out == null) out = s.asQuantity(n);
                else out.add(n);
                max -= n;
                v.getInventory().setItem(i, n >= s.getAmount() ? null : s.asQuantity(s.getAmount() - n));
                manager.markChunkDirty(v.pos);
            }
        }
        return out;
    }

    @Override
    public ItemStack extract(int max) {
        ItemStack first = peek();
        return first == null ? null : take(first, Math.min(max, first.getMaxStackSize()));
    }

    @Override
    public void restore(ItemStack stack) {
        ItemStack left = accept(stack);
        if (left != null) ItemMoves.drop(center(), left);
    }

    // ------------------------------------------------------------- hoppers

    @Override
    public void tick(long tick) {
        // Hoppers move an item every 8 ticks; so does a vault with them.
        if ((tick + pos.hashCode()) % 8 != 0) return;
        for (BlockFace f : Orient.SIX) {
            Block b = block().getRelative(f);
            if (b.getType() != Material.HOPPER) continue;
            if (!(b.getBlockData() instanceof org.bukkit.block.data.type.Hopper data) || !data.isEnabled()) continue;
            if (!(b.getState(false) instanceof Hopper hopper)) continue;
            Inventory h = hopper.getInventory();
            if (f == BlockFace.DOWN) {
                // A hopper underneath pulls from the vault, as it would from a chest.
                ItemStack first = peek(s -> fits(h, s));
                if (first != null) {
                    ItemStack one = take(first, 1);
                    if (one != null) h.addItem(one);
                }
            } else if (data.getFacing() == f.getOppositeFace()) {
                // A hopper pointing into the vault feeds it.
                for (int i = 0; i < h.getSize(); i++) {
                    ItemStack s = h.getItem(i);
                    if (s == null || s.isEmpty() || room(s.asOne()) <= 0) continue;
                    accept(s.asOne());
                    h.setItem(i, s.getAmount() <= 1 ? null : s.asQuantity(s.getAmount() - 1));
                    break;
                }
            }
        }
    }

    /** Whether one of {@code s} fits in the hopper. */
    private static boolean fits(Inventory h, ItemStack s) {
        for (ItemStack in : h.getStorageContents()) if (ItemAcceptor.roomIn(in, s.asOne()) > 0) return true;
        return false;
    }

    // ---------------------------------------------------------------- menu

    @Override
    public boolean onUse(Player player, ItemStack hand, boolean sneaking) {
        open(player);
        return true;
    }

    /** Opens this block's page of the vault. */
    public void open(Player player) {
        List<ItemVault> group = group();
        int page = group.indexOf(this);
        Inventory in = getInventory();
        for (int i = SLOTS; i < SLOTS + 9; i++) in.setItem(i, button(Material.GRAY_STAINED_GLASS_PANE, " ", null));
        if (page > 0) in.setItem(SLOTS, button(Material.ARROW, "Previous block", "prev"));
        if (page < group.size() - 1) in.setItem(SLOTS + 8, button(Material.ARROW, "Next block", "next"));
        in.setItem(SLOTS + 4, button(Material.PAPER, "Block " + (page + 1) + " of " + group.size()
                + ": " + group.size() * SLOTS + " stacks in all", null));
        player.openInventory(in);
        player.playSound(center(), Sound.BLOCK_IRON_DOOR_OPEN, 0.4f, 1.3f);
    }

    /** Called by the menu listener for a click on a page button; true if it was one. */
    public boolean press(Player player, int slot) {
        if (slot < SLOTS || slot >= SLOTS + 9) return false;
        String what = getInventory().getItem(slot) == null ? null
                : getInventory().getItem(slot).getPersistentDataContainer().get(NAV, PersistentDataType.STRING);
        if (!"next".equals(what) && !"prev".equals(what)) return true;
        List<ItemVault> group = group();
        int page = group.indexOf(this) + (what.equals("next") ? 1 : -1);
        if (page < 0 || page >= group.size()) return true;
        ItemVault next = group.get(page);
        Bukkit.getScheduler().runTask(manager.plugin(), () -> {
            if (next.isRegistered() && player.isOnline()) next.open(player);
        });
        return true;
    }

    private static ItemStack button(Material m, String name, String nav) {
        ItemStack s = ItemStack.of(m);
        s.setData(DataComponentTypes.ITEM_NAME, Component.text(name, NamedTextColor.WHITE)
                .decoration(TextDecoration.ITALIC, false));
        s.setData(DataComponentTypes.MAX_STACK_SIZE, 1);
        s.editPersistentDataContainer(pdc -> pdc.set(NAV, PersistentDataType.STRING, nav == null ? "" : nav));
        if (nav == null && m == Material.GRAY_STAINED_GLASS_PANE) s.editMeta(meta -> meta.setHideTooltip(true));
        return s;
    }

    /** Whether {@code stack} is one of the menu's page buttons (never a real item). */
    public static boolean isButton(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getPersistentDataContainer().has(NAV, PersistentDataType.STRING);
    }

    private void closeViews() {
        if (inv == null) return;
        for (HumanEntity h : new ArrayList<>(inv.getViewers())) h.closeInventory();
    }

    @Override
    public void onRemoved() {
        closeViews();
        for (int i = 0; i < SLOTS; i++) {
            ItemStack s = slot(i);
            if (s != null) ItemMoves.drop(center(), s);
        }
        if (inv != null) inv.clear();
    }

    @Override
    public void onUnregistered() {
        closeViews();
    }

    // -------------------------------------------------------------- visuals

    @Override
    public void onNeighborChanged() {
        int next = neighbourMask();
        if (next == mask || body == null) return;
        mask = next;
        body.setModel(model(mask));
    }

    private int neighbourMask() {
        int m = 0;
        for (int i = 0; i < MASK_ORDER.length; i++) {
            if (isRegistered() && manager.at(pos.rel(MASK_ORDER[i])) instanceof ItemVault) m |= 1 << i;
        }
        return m;
    }

    /** The model for a block with vault neighbours on the sides in {@code mask}. */
    public static String model(int mask) {
        return "item_vault_" + mask;
    }

    @Override
    protected void createParts() {
        mask = neighbourMask();
        body = new DisplayPart(model(mask), new Quaternionf(), false);
        parts.add(body);
    }

    // ---------------------------------------------------------- persistence

    @Override
    public void save(PersistentDataContainer data) {
        ItemStack[] items = new ItemStack[SLOTS];
        boolean any = false;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack s = slot(i);
            items[i] = s == null ? ItemStack.empty() : s;
            any |= s != null;
        }
        if (any) data.set(ITEMS, PersistentDataType.BYTE_ARRAY, ItemStack.serializeItemsAsBytes(items));
    }

    @Override
    public void load(PersistentDataContainer data) {
        byte[] bytes = data.get(ITEMS, PersistentDataType.BYTE_ARRAY);
        if (bytes == null) return;
        ItemStack[] items = ItemStack.deserializeItemsFromBytes(bytes);
        Inventory in = getInventory();
        for (int i = 0; i < SLOTS && i < items.length; i++) {
            in.setItem(i, items[i] == null || items[i].isEmpty() ? null : items[i]);
        }
    }

    @Override
    public String detail() {
        List<ItemVault> group = group();
        int used = 0;
        for (ItemVault v : group) for (int i = 0; i < SLOTS; i++) if (v.slot(i) != null) used++;
        return used + " of " + group.size() * SLOTS + " stacks used (" + group.size()
                + (group.size() == 1 ? " block)" : " blocks)");
    }
}
