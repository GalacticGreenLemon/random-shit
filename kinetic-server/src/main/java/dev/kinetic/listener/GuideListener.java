package dev.kinetic.listener;

import dev.kinetic.item.Guide;
import dev.kinetic.item.KItem;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Using the guide: right-click a machine with it to watch that machine's
 * ponder scene, or anywhere else to pick one. New players get a copy.
 */
public final class GuideListener implements Listener {
    private final Plugin plugin;
    private final MachineManager manager;
    private final NamespacedKey given;
    private final Map<UUID, Integer> opened = new HashMap<>();

    public GuideListener(Plugin plugin, MachineManager manager) {
        this.plugin = plugin;
        this.manager = manager;
        this.given = new NamespacedKey(plugin, "got_guide");
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = e.getItem();
        if (!Guide.is(item)) return;
        if (Guide.outdated(item)) Guide.refresh(item);
        Player p = e.getPlayer();
        Block clicked = e.getClickedBlock();
        Machine machine = clicked == null ? null : manager.at(clicked);
        // Chests, doors and lecterns (which take the book) work as usual.
        if (machine == null && clicked != null && clicked.getType().isInteractable()
                && (!p.isSneaking() || clicked.getType() == Material.LECTERN)) return;
        e.setUseItemInHand(Event.Result.DENY);
        e.setUseInteractedBlock(Event.Result.DENY);
        int now = Bukkit.getCurrentTick();
        Integer last = opened.put(p.getUniqueId(), now);
        if (last != null && now - last <= 2) return; // the other hand, or the same click again
        // A machine: watch how it works. Anywhere else: pick one to watch.
        if (machine != null && dev.kinetic.ponder.Ponder.get().start(p, machine.type().item())) return;
        dev.kinetic.ponder.PonderMenu.open(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!plugin.getConfig().getBoolean("guide.give-on-first-join", true)) return;
        Player p = e.getPlayer();
        if (p.getPersistentDataContainer().has(given, PersistentDataType.BYTE)) return;
        p.getPersistentDataContainer().set(given, PersistentDataType.BYTE, (byte) 1);
        p.getInventory().addItem(Guide.stack()).values()
                .forEach(left -> p.getWorld().dropItem(p.getLocation(), left));
    }

    /** Opens the guide's pages (or one item's) for a player. Returns false if the item has no entry. */
    public static boolean open(Player p, KItem item) {
        net.kyori.adventure.inventory.Book book = item == null ? Guide.book() : Guide.entry(item);
        if (book == null) return false;
        p.openBook(book);
        return true;
    }
}
