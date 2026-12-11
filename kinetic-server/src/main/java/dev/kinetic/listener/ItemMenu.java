package dev.kinetic.listener;

import dev.kinetic.item.Guide;
import dev.kinetic.item.KItem;
import dev.kinetic.util.Text;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * A chest-style catalogue of every Kinetic item. The client's creative tabs
 * can't be extended by a server, so this stands in for them: creative players
 * and admins take items out of it, everyone else can browse it.
 */
public final class ItemMenu implements Listener {

    private static final class Holder implements InventoryHolder {
        private Inventory inventory;
        private final boolean canTake;

        Holder(boolean canTake) {
            this.canTake = canTake;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public static boolean canTake(Player player) {
        return player.getGameMode() == GameMode.CREATIVE || player.hasPermission("kinetic.admin");
    }

    public static void open(Player player) {
        boolean admin = player.hasPermission("kinetic.admin");
        boolean take = canTake(player);
        List<KItem> items = new ArrayList<>();
        for (KItem item : KItem.values()) {
            if (item == KItem.INFINITE_MOTOR && !admin) continue;
            items.add(item);
        }
        int rows = Math.max(1, Math.min(6, (items.size() + 9) / 9));
        Holder holder = new Holder(take);
        Inventory inv = Bukkit.createInventory(holder, rows * 9,
                Component.text(take ? "Kinetic Items" : "Kinetic Items (craft these)"));
        holder.inventory = inv;
        for (int i = 0; i < items.size() && i < inv.getSize(); i++) inv.setItem(i, items.get(i).stack());
        if (items.size() < inv.getSize()) inv.setItem(items.size(), Guide.stack());
        player.openInventory(inv);
        if (!take) {
            player.sendMessage(Text.prefix().append(Text.info(
                    "Look up recipes in the recipe book; creative players can take items straight from this menu.")));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Holder holder)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) {
            // Your own inventory works as usual, except moves that would put items into the menu.
            if (e.isShiftClick() || e.getClick() == ClickType.DOUBLE_CLICK) e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player player)) return;
        if (Guide.is(e.getCurrentItem())) {
            // The guide is free for anyone.
            player.getInventory().addItem(Guide.stack()).values()
                    .forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
            player.playSound(player, Sound.UI_BUTTON_CLICK, 0.4f, 1.4f);
            return;
        }
        KItem item = KItem.of(e.getCurrentItem());
        if (item == null) return;
        if (!holder.canTake) {
            player.sendMessage(Text.prefix().append(Component.text(item.displayName() + " is crafted; see the recipe book.",
                    NamedTextColor.YELLOW)));
            return;
        }
        ItemStack give = item.stack();
        boolean fullStack = e.getClick() == ClickType.SHIFT_LEFT || e.getClick() == ClickType.SHIFT_RIGHT
                || e.getClick() == ClickType.MIDDLE;
        if (fullStack) give.setAmount(give.getMaxStackSize());
        ItemStack cursor = e.getCursor();
        if (!fullStack && (cursor.isEmpty() || cursor.isSimilar(give)) && e.getClick() != ClickType.NUMBER_KEY) {
            // Behave like the creative menu: build up a stack on the cursor.
            if (cursor.isEmpty()) {
                e.getView().setCursor(give);
            } else if (cursor.getAmount() < cursor.getMaxStackSize()) {
                cursor.setAmount(cursor.getAmount() + 1);
                e.getView().setCursor(cursor);
            }
        } else if (e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0) {
            player.getInventory().setItem(e.getHotbarButton(), give);
        } else {
            player.getInventory().addItem(give).values()
                    .forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
        }
        player.playSound(player, Sound.UI_BUTTON_CLICK, 0.4f, 1.4f);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Holder)) return;
        int topSize = e.getView().getTopInventory().getSize();
        for (int slot : e.getRawSlots()) {
            if (slot < topSize) {
                e.setCancelled(true);
                return;
            }
        }
    }
}
