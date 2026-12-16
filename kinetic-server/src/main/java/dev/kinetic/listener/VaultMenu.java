package dev.kinetic.listener;

import dev.kinetic.machine.impl.ItemVault;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

/**
 * An Item Vault's menu: the top rows are the block's storage and work like a
 * chest; the bottom row holds page buttons, which can't be taken or covered.
 */
public final class VaultMenu implements Listener {

    @EventHandler(ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof ItemVault vault)) return;
        if (e.getClickedInventory() == top && e.getSlot() >= ItemVault.SLOTS) {
            e.setCancelled(true);
            if (e.getWhoClicked() instanceof Player p) vault.press(p, e.getSlot());
            return;
        }
        // Gathering a stack by double-click could reach into the button row.
        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR && ItemVault.isButton(e.getCursor())) e.setCancelled(true);
        if (ItemVault.isButton(e.getCurrentItem()) || ItemVault.isButton(e.getCursor())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof ItemVault)) return;
        for (int slot : e.getRawSlots()) {
            if (slot >= ItemVault.SLOTS && slot < ItemVault.SLOTS + 9) {
                e.setCancelled(true);
                return;
            }
        }
    }
}
