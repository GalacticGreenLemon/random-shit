package dev.kinetic.listener;

import dev.kinetic.item.KItem;
import dev.kinetic.item.Recipes;
import org.bukkit.Keyed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;

/** Custom items are built on clocks; don't let vanilla recipes treat them as clocks. */
public final class CraftGuard implements Listener {
    @EventHandler
    public void onPrepare(PrepareItemCraftEvent e) {
        Recipe recipe = e.getRecipe();
        if (recipe == null) return;
        if (recipe instanceof Keyed k && Recipes.ours(k.getKey())) return;
        for (ItemStack s : e.getInventory().getMatrix()) {
            if (KItem.of(s) != null) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }
}
