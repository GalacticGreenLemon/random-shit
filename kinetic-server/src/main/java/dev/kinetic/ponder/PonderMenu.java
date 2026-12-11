package dev.kinetic.ponder;

import dev.kinetic.item.Guide;
import dev.kinetic.item.KItem;
import dev.kinetic.util.Text;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemLore;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Pick a machine to ponder: click to watch its scene, right-click to read its page. */
public final class PonderMenu implements Listener {
    private static final class Holder implements InventoryHolder {
        private Inventory inventory;
        private final List<KItem> items = new ArrayList<>();

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public static void open(Player player) {
        Holder holder = new Holder();
        for (KItem item : KItem.values()) {
            if (item == KItem.INFINITE_MOTOR && !player.hasPermission("kinetic.admin")) continue;
            if (item == KItem.COPPER_SHEET || item == KItem.GOLD_SHEET) continue;
            holder.items.add(item);
        }
        int rows = Math.max(1, Math.min(6, (holder.items.size() + 8) / 9));
        Inventory inv = Bukkit.createInventory(holder, rows * 9, Component.text("Ponder: pick a machine"));
        holder.inventory = inv;
        for (int i = 0; i < holder.items.size() && i < inv.getSize(); i++) {
            ItemStack icon = holder.items.get(i).stack();
            List<Component> lore = new ArrayList<>(icon.getData(DataComponentTypes.LORE).lines());
            lore.add(Component.empty());
            lore.add(Text.plain("Click: watch how it works", Text.BRASS));
            lore.add(Text.plain("Right-click: read its page", NamedTextColor.GRAY));
            icon.setData(DataComponentTypes.LORE, ItemLore.lore(lore));
            inv.setItem(i, icon);
        }
        player.openInventory(inv);
    }

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Holder holder)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        if (!(e.getWhoClicked() instanceof Player player)) return;
        int slot = e.getSlot();
        if (slot < 0 || slot >= holder.items.size()) return;
        KItem item = holder.items.get(slot);
        player.playSound(player, Sound.UI_BUTTON_CLICK, 0.4f, 1.4f);
        if (e.isRightClick()) {
            Book book = Guide.entry(item);
            player.closeInventory();
            if (book != null) player.openBook(book);
            return;
        }
        player.closeInventory();
        Ponder.get().start(player, item);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof Holder) e.setCancelled(true);
    }
}
