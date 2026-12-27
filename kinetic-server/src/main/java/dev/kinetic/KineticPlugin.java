package dev.kinetic;

import dev.kinetic.command.KineticCommand;
import dev.kinetic.item.Processing;
import dev.kinetic.item.Recipes;
import dev.kinetic.listener.ChunkListener;
import dev.kinetic.listener.CraftGuard;
import dev.kinetic.listener.DigListener;
import dev.kinetic.listener.ItemMenu;
import dev.kinetic.listener.MachineListener;
import dev.kinetic.listener.WrenchHud;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.pack.PackServer;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.WorldSaveEvent;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class KineticPlugin extends JavaPlugin implements Listener {
    private MachineManager machines;
    private dev.kinetic.contraption.CartContraptions carts;
    private dev.kinetic.ponder.Ponder ponder;
    private PackServer pack;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        migrateConfig();
        Processing.init();
        Recipes.register(this);

        machines = new MachineManager(this);
        carts = new dev.kinetic.contraption.CartContraptions(this, machines);
        pack = new PackServer(this);
        pack.start(getFile());

        DigListener dig = new DigListener(machines);
        WrenchHud hud = new WrenchHud(machines);
        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new MachineListener(machines), this);
        pm.registerEvents(dig, this);
        pm.registerEvents(new ChunkListener(this, machines), this);
        pm.registerEvents(new CraftGuard(), this);
        pm.registerEvents(new ItemMenu(), this);
        pm.registerEvents(new dev.kinetic.listener.GuideListener(this, machines), this);
        ponder = new dev.kinetic.ponder.Ponder(this, machines);
        pm.registerEvents(ponder, this);
        pm.registerEvents(new dev.kinetic.ponder.PonderMenu(), this);
        pm.registerEvents(pack, this);
        pm.registerEvents(carts, this);
        dev.kinetic.listener.GlueListener glue = new dev.kinetic.listener.GlueListener();
        pm.registerEvents(glue, this);
        dev.kinetic.listener.ArmListener arms = new dev.kinetic.listener.ArmListener(machines);
        pm.registerEvents(arms, this);
        dev.kinetic.listener.BeltListener belts = new dev.kinetic.listener.BeltListener(machines);
        pm.registerEvents(belts, this);
        pm.registerEvents(new dev.kinetic.listener.VaultMenu(), this);
        pm.registerEvents(this, this);

        registerCommand("kinetic", "Kinetic machines", List.of("kin"), new KineticCommand(this));

        machines.loadAll();
        carts.loadAll();
        getServer().getScheduler().runTaskTimer(this, () -> {
            machines.tick();
            carts.tick();
            dig.tick();
            ponder.tick();
        }, 1, 1);
        getServer().getScheduler().runTaskTimer(this, hud::tick, 5, 4);
        getServer().getScheduler().runTaskTimer(this, glue::tick, 7, 6);
        getServer().getScheduler().runTaskTimer(this, arms::tick, 9, 6);
        getServer().getScheduler().runTaskTimer(this, belts::tick, 11, 5);

        // Covers /reload or a late enable with players already online.
        for (Player p : getServer().getOnlinePlayers()) p.discoverRecipes(Recipes.keys());
        getLogger().info("Kinetic enabled: " + machines.all().size() + " machines loaded.");
    }

    @Override
    public void onDisable() {
        if (ponder != null) ponder.shutdown();
        if (carts != null) carts.shutdown();
        if (machines != null) machines.shutdown();
        dev.kinetic.contraption.Glue.clear();
        if (pack != null) pack.stop();
        Recipes.unregister();
    }

    /**
     * Version 1 configs default to serving the pack on a second port, which
     * most hosts don't open. Rewrite them with the current file (and its
     * comments), carrying over anything the owner changed.
     */
    private void migrateConfig() {
        FileConfiguration old = getConfig();
        if (old.getInt("config-version", 1) >= 2) return;
        File file = new File(getDataFolder(), "config.yml");
        File backup = new File(getDataFolder(), "config-v1.yml");
        try {
            Files.copy(file.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            getLogger().warning("Could not back up config.yml before updating it: " + e);
            return;
        }
        Map<String, Object> carried = new LinkedHashMap<>();
        for (String key : old.getKeys(true)) {
            if (old.isConfigurationSection(key)) continue;
            carried.put(key, old.get(key));
        }
        saveResource("config.yml", true);
        reloadConfig();
        FileConfiguration fresh = getConfig();
        for (Map.Entry<String, Object> e : carried.entrySet()) {
            if (e.getKey().equals("config-version")) continue;
            if (e.getKey().equals("resource-pack.mode") && "self-host".equals(e.getValue())) continue; // the old default
            if (fresh.contains(e.getKey())) fresh.set(e.getKey(), e.getValue());
        }
        saveConfig();
        getLogger().info("Updated config.yml to version 2 (old copy saved as config-v1.yml). "
                + "The resource pack is now served on the game port; port 8163 no longer needs to be open.");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        e.getPlayer().discoverRecipes(Recipes.keys());
        // Left mid-ride (or the server stopped): give them their gravity back.
        dev.kinetic.contraption.LinearMove.letGo(e.getPlayer());
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        dev.kinetic.contraption.LinearMove.letGo(e.getPlayer());
    }

    @EventHandler
    public void onWorldSave(WorldSaveEvent e) {
        machines.flush();
    }

    public MachineManager machines() {
        return machines;
    }

    public dev.kinetic.contraption.CartContraptions carts() {
        return carts;
    }

    public PackServer pack() {
        return pack;
    }
}
