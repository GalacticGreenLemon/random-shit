package dev.kinetic.listener;

import dev.kinetic.KineticPlugin;
import dev.kinetic.machine.MachineManager;
import org.bukkit.Chunk;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;

/** Machines live in chunk data: they come and go with their chunk. */
public final class ChunkListener implements Listener {
    private final KineticPlugin plugin;
    private final MachineManager manager;

    public ChunkListener(KineticPlugin plugin, MachineManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @EventHandler
    public void onLoad(ChunkLoadEvent e) {
        Chunk chunk = e.getChunk();
        // Spawn the display entities a tick later, once the chunk is fully in.
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (chunk.isLoaded()) manager.loadChunk(chunk);
        });
    }

    @EventHandler
    public void onUnload(ChunkUnloadEvent e) {
        manager.unloadChunk(e.getChunk());
    }
}
