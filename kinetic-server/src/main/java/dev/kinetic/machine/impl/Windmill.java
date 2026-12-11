package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/** Sails in front of a bearing. Faster when built higher up, faster in storms. */
public class Windmill extends Machine {
    private static final NamespacedKey REVERSE = new NamespacedKey("kinetic", "reverse");
    private double generated;
    private boolean reverse;
    private String problem;

    public Windmill(MachineManager manager, Pos pos) {
        super(manager, MachineType.WINDMILL, pos);
        setFacing(BlockFace.NORTH);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return face == facing.getOppositeFace();
    }

    @Override
    public double generatedSpeed() {
        return generated;
    }

    @Override
    public double capacityPerRpm() {
        return 32;
    }

    @Override
    public boolean onUse(Player player, ItemStack hand, boolean sneaking) {
        if (!hand.getType().isAir()) return false;
        reverse = !reverse;
        generated = 0;
        manager.markDirty(this);
        manager.markChunkDirty(pos);
        player.sendActionBar(net.kyori.adventure.text.Component.text("Sails now turn " + (reverse ? "counter-clockwise" : "clockwise")));
        return true;
    }

    @Override
    public void tick(long tick) {
        if ((tick + pos.hashCode()) % 40 != 0) return;
        double next = computeSpeed();
        if (next != generated) {
            generated = next;
            manager.markDirty(this);
        }
    }

    private double computeSpeed() {
        Block front = block().getRelative(facing);
        BlockFace[] plane = Orient.perpendicular(axis);
        for (int u = -2; u <= 2; u++) {
            for (int v = -2; v <= 2; v++) {
                Block b = front.getRelative(plane[0].getModX() * u + plane[1].getModX() * v,
                        plane[0].getModY() * u + plane[1].getModY() * v,
                        plane[0].getModZ() * u + plane[1].getModZ() * v);
                if (!b.isPassable() || b.isLiquid()) {
                    problem = "Sails are blocked at " + b.getX() + " " + b.getY() + " " + b.getZ();
                    return 0;
                }
            }
        }
        World w = world();
        double rpm = 8 + Math.max(0, Math.min(16, (pos.y() - 64) / 8.0));
        if (w.hasStorm()) rpm *= 1.5;
        rpm = Math.min(24, Math.round(rpm));
        problem = null;
        // "Clockwise" as seen from the front.
        double sign = -Orient.sign(facing) * (reverse ? -1 : 1);
        return rpm * sign;
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("windmill_bearing", Orient.facing(facing), false));
        parts.add(new DisplayPart("windmill_sails", Orient.facing(facing), true).scale(2.5f));
    }

    @Override
    public void save(PersistentDataContainer data) {
        data.set(REVERSE, PersistentDataType.BOOLEAN, reverse);
    }

    @Override
    public void load(PersistentDataContainer data) {
        reverse = data.getOrDefault(REVERSE, PersistentDataType.BOOLEAN, false);
    }

    @Override
    public String detail() {
        return problem;
    }
}
