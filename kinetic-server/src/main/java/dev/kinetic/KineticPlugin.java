package dev.kinetic;

import dev.kinetic.command.KineticCommand;
import dev.kinetic.item.Processing;
import dev.kinetic.item.Recipes;
import dev.kinetic.listener.ChunkListener;
import dev.kinetic.listener.CraftGuard;
import dev.kinetic.listener.DigListener;
import dev.kinetic.listener.MachineListener;
import dev.kinetic.listener.WrenchHud;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.pack.PackServer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.WorldSaveEvent;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class KineticPlugin extends JavaPlugin implements Listener {
    private MachineManager machines;
    private PackServer pack;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Processing.init();
        Recipes.register(this);

        machines = new MachineManager(this);
        pack = new PackServer(this);
        pack.start(getFile());

        DigListener dig = new DigListener(machines);
        WrenchHud hud = new WrenchHud(machines);
        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new MachineListener(machines), this);
        pm.registerEvents(dig, this);
        pm.registerEvents(new ChunkListener(this, machines), this);
        pm.registerEvents(new CraftGuard(), this);
        pm.registerEvents(pack, this);
        pm.registerEvents(this, this);

        registerCommand("kinetic", "Kinetic machines", List.of("kin"), new KineticCommand(this));

        machines.loadAll();
        getServer().getScheduler().runTaskTimer(this, () -> {
            machines.tick();
            dig.tick();
        }, 1, 1);
        getServer().getScheduler().runTaskTimer(this, hud::tick, 5, 4);

        // Covers /reload or a late enable with players already online.
        for (Player p : getServer().getOnlinePlayers()) p.discoverRecipes(Recipes.keys());
        getLogger().info("Kinetic enabled: " + machines.all().size() + " machines loaded.");
    }

    @Override
    public void onDisable() {
        if (machines != null) machines.shutdown();
        if (pack != null) pack.stop();
        Recipes.unregister();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        e.getPlayer().discoverRecipes(Recipes.keys());
    }

    @EventHandler
    public void onWorldSave(WorldSaveEvent e) {
        machines.flush();
    }

    public MachineManager machines() {
        return machines;
    }

    public PackServer pack() {
        return pack;
    }
}
