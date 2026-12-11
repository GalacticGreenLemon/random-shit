package dev.kinetic.machine.impl;

import dev.kinetic.item.Processing;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.ItemMoves;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pushes (or pulls) entities along its facing. If the air passes through a
 * heat source or water right in front of it, items caught in the flow are
 * smelted or washed.
 */
public class Fan extends Machine {
    private enum Mode { NONE, SMELT, WASH }

    private static final int PROCESS_TICKS = 40;
    private final Map<UUID, Integer> exposure = new HashMap<>();

    public Fan(MachineManager manager, Pos pos) {
        super(manager, MachineType.FAN, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return face == facing.getOppositeFace();
    }

    @Override
    public double impactPerRpm() {
        return 2;
    }

    private Mode mode(Block catalyst) {
        Material m = catalyst.getType();
        return switch (m) {
            case LAVA, FIRE, SOUL_FIRE -> Mode.SMELT;
            case CAMPFIRE, SOUL_CAMPFIRE -> catalyst.getBlockData() instanceof Lightable l && l.isLit() ? Mode.SMELT : Mode.NONE;
            case WATER -> Mode.WASH;
            default -> Mode.NONE;
        };
    }

    @Override
    public void tick(long tick) {
        if (speed == 0) {
            exposure.clear();
            return;
        }
        int maxRange = (int) Math.min(16, 3 + Math.abs(speed) / 8);
        Block self = block();
        int range = 0;
        for (int i = 1; i <= maxRange; i++) {
            Block b = self.getRelative(facing, i);
            boolean catalyst = i == 1 && mode(b) != Mode.NONE; // campfires let air through
            if (!catalyst && (!b.isPassable() || manager.at(b) != null)) break;
            range = i;
        }
        if (range == 0) return;

        boolean push = speed * Orient.sign(facing) > 0;
        Vector dir = Orient.vector(facing);
        Vector flow = dir.clone().multiply(push ? 1 : -1);
        double strength = Math.min(0.12, 0.025 + Math.abs(speed) / 256 * 0.1);

        Location origin = center();
        BoundingBox box = BoundingBox.of(self.getRelative(facing), self.getRelative(facing, range)).expand(0.05);
        Mode mode = mode(self.getRelative(facing));

        for (Entity e : world().getNearbyEntities(box, this::blowable)) {
            double dist = e.getLocation().toVector().subtract(origin.toVector()).dot(dir);
            double falloff = Math.max(0.25, 1 - dist / (range + 1));
            Vector v = e.getVelocity().add(flow.clone().multiply(strength * falloff));
            // Items drift slowly through a processing flow so they get cooked/washed on the way.
            double cap = e instanceof Item ? (mode != Mode.NONE ? 0.06 : 0.22) : 0.6;
            double along = v.dot(flow);
            if (along > cap) v.subtract(flow.clone().multiply(along - cap));
            else if (along < -cap && e instanceof Item) v.subtract(flow.clone().multiply(along + cap));
            e.setVelocity(v);
            if (e instanceof Item item && mode != Mode.NONE && tick % 5 == 0) expose(item, mode);
        }
        if (tick % 40 == 0) exposure.keySet().removeIf(id -> {
            Entity e = world().getEntity(id);
            return e == null || !e.isValid() || !box.clone().expand(4).overlaps(e.getBoundingBox());
        });

        if (tick % 4 == 0) {
            Location p = origin.clone().add(dir.clone().multiply(0.6 + Math.random() * range));
            p.add((Math.random() - 0.5) * 0.8, (Math.random() - 0.5) * 0.8, (Math.random() - 0.5) * 0.8);
            Vector pv = flow.clone().multiply(0.25);
            world().spawnParticle(Particle.CLOUD, p, 0, pv.getX(), pv.getY(), pv.getZ(), 0.3);
        }
    }

    private boolean blowable(Entity e) {
        if (e instanceof Display || e instanceof Interaction) return false;
        if (e instanceof Player p) return !p.isFlying() && p.getGameMode() != org.bukkit.GameMode.SPECTATOR;
        return true;
    }

    private void expose(Item item, Mode mode) {
        ItemStack stack = item.getItemStack();
        boolean processable = mode == Mode.SMELT ? Processing.smelt(stack) != null : Processing.wash(stack) != null;
        if (!processable) return;
        int t = exposure.merge(item.getUniqueId(), 5, Integer::sum);
        Location at = item.getLocation().add(0, 0.2, 0);
        if (mode == Mode.SMELT) world().spawnParticle(Particle.SMOKE, at, 2, 0.1, 0.1, 0.1, 0.01);
        else world().spawnParticle(Particle.SPLASH, at, 4, 0.15, 0.1, 0.15, 0.0);
        if (t < PROCESS_TICKS) return;
        exposure.remove(item.getUniqueId());
        List<ItemStack> results;
        if (mode == Mode.SMELT) {
            ItemStack r = Processing.smelt(stack);
            results = Processing.split(r, r.getAmount() * stack.getAmount());
            world().spawnParticle(Particle.FLAME, at, 6, 0.15, 0.15, 0.15, 0.01);
            world().playSound(at, Sound.BLOCK_FIRE_EXTINGUISH, 0.2f, 1.6f);
        } else {
            results = Processing.roll(Processing.wash(stack), stack.getAmount());
            world().playSound(at, Sound.ENTITY_GENERIC_SPLASH, 0.2f, 1.4f);
        }
        Iterator<ItemStack> it = results.iterator();
        if (it.hasNext()) {
            item.setItemStack(it.next());
            while (it.hasNext()) ItemMoves.drop(item.getLocation(), it.next()).setVelocity(item.getVelocity());
        } else {
            item.remove();
        }
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("fan_casing", Orient.facing(facing), false));
        parts.add(new DisplayPart("fan_blades", Orient.facing(facing), true));
    }

    @Override
    public String detail() {
        Mode m = mode(block().getRelative(facing));
        return switch (m) {
            case SMELT -> "Smelting items in the airflow";
            case WASH -> "Washing items in the airflow";
            default -> null;
        };
    }
}
