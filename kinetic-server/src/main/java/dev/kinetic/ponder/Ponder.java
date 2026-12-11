package dev.kinetic.ponder;

import dev.kinetic.item.KItem;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.util.Text;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Ponder scenes: animated 3D explanations of each machine, played on a small
 * stage in front of the player who asked (nobody else sees them).
 */
public final class Ponder implements Listener {
    private static Ponder instance;

    private final Plugin plugin;
    private final MachineManager manager;
    private final Map<UUID, Session> sessions = new HashMap<>();

    public Ponder(Plugin plugin, MachineManager manager) {
        this.plugin = plugin;
        this.manager = manager;
        instance = this;
    }

    public static Ponder get() {
        return instance;
    }

    /** Plays the scene for an item. False if it has none. */
    public boolean start(Player p, KItem item) {
        Scene scene = Scenes.forItem(item);
        if (scene == null) return false;
        stop(p);
        Session session = new Session(plugin, manager, p, scene);
        sessions.put(p.getUniqueId(), session);
        p.sendMessage(Text.prefix().append(Component.text("Pondering: ", NamedTextColor.GRAY))
                .append(Component.text(scene.title(), Text.BRASS)));
        controls(p, false);
        return true;
    }


    public boolean watching(Player p) {
        return sessions.containsKey(p.getUniqueId());
    }

    public void stop(Player p) {
        Session s = sessions.remove(p.getUniqueId());
        if (s != null) s.close();
    }

    public void next(Player p) {
        Session s = sessions.get(p.getUniqueId());
        if (s != null) s.next();
    }

    public void replay(Player p) {
        Session s = sessions.get(p.getUniqueId());
        if (s != null) {
            s.replay();
            controls(p, false);
        }
    }

    public void tick() {
        for (Map.Entry<UUID, Session> e : new ArrayList<>(sessions.entrySet())) {
            if (!e.getValue().tick()) {
                e.getValue().close();
                sessions.remove(e.getKey());
            }
        }
    }

    public void shutdown() {
        for (Session s : sessions.values()) s.close();
        sessions.clear();
    }

    /** The clickable controls, in chat. */
    static void controls(Player p, boolean ended) {
        Component bar = Component.text("  ");
        if (!ended) bar = bar.append(button("Next step", "/kinetic ponder next", "Skip to the next step")).append(Component.text("  "));
        bar = bar.append(button("Replay", "/kinetic ponder replay", "Watch it again from the start"))
                .append(Component.text("  "))
                .append(button("Close", "/kinetic ponder close", "Put the scene away"))
                .append(Component.text("  "))
                .append(button("Other machines", "/kinetic ponder", "Pick another machine to ponder"));
        p.sendMessage(bar);
    }

    private static Component button(String label, String command, String hover) {
        return Component.text("[" + label + "]", Text.BRASS)
                .decoration(TextDecoration.BOLD, true)
                .clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(Component.text(hover)));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        stop(e.getPlayer());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        stop(e.getPlayer());
    }
}
