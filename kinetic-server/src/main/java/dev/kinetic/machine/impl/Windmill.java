package dev.kinetic.machine.impl;

import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Windmill bearing: build sails (any wool) on its front, assemble them, and
 * the wind turns them. More sails turn faster and carry more stress; higher
 * up and in storms there's more wind.
 */
public class Windmill extends Bearing {
    private static final NamespacedKey REVERSE = new NamespacedKey("kinetic", "reverse");
    public static final int MIN_SAILS = 8;

    private double generated;
    private int sails;
    private boolean reverse;

    public Windmill(MachineManager manager, Pos pos) {
        super(manager, MachineType.WINDMILL, pos, "windmill");
        setFacing(org.bukkit.block.BlockFace.NORTH);
    }

    @Override
    public double generatedSpeed() {
        return generated;
    }

    @Override
    public double capacityPerRpm() {
        return 8 + sails / 2.0;
    }

    @Override
    protected boolean onSneakUse(Player player) {
        reverse = !reverse;
        recompute();
        manager.markChunkDirty(pos);
        player.sendActionBar(Component.text("Sails now turn " + (reverse ? "counter-clockwise" : "clockwise"), NamedTextColor.GRAY));
        return true;
    }

    @Override
    protected void onAssemblyChanged() {
        sails = contraption == null ? 0 : contraption.sailCount();
        recompute();
    }

    @Override
    public void tick(long tick) {
        super.tick(tick);
        if ((tick + pos.hashCode()) % 40 == 0) recompute();
    }

    private void recompute() {
        double next = computeSpeed();
        if (next != generated) {
            generated = next;
            manager.markDirty(this);
        }
    }

    private double computeSpeed() {
        if (contraption == null) return 0;
        return windRpm(sails, pos.y(), world().hasStorm()) * spinSign(facing, reverse);
    }

    /** How fast the wind turns this many sails at height {@code y} (RPM, unsigned), or 0 with too few. */
    public static double windRpm(int sails, double y, boolean storm) {
        if (sails < MIN_SAILS) return 0;
        double rpm = sails / 4.0;
        // Up to half again as fast 128 blocks above sea level, and in storms.
        rpm *= 1 + Math.max(0, Math.min(0.5, (y - 64) / 256.0));
        if (storm) rpm *= 1.5;
        return Math.max(1, Math.min(24, Math.round(rpm)));
    }

    /** "Clockwise" as seen from the front, unless reversed. */
    public static int spinSign(org.bukkit.block.BlockFace facing, boolean reverse) {
        return -Orient.sign(facing) * (reverse ? -1 : 1);
    }

    public boolean reversed() {
        return reverse;
    }

    public void setReversed(boolean reverse) {
        this.reverse = reverse;
        recompute();
        manager.markChunkDirty(pos);
    }

    @Override
    public void save(PersistentDataContainer data) {
        super.save(data);
        data.set(REVERSE, PersistentDataType.BOOLEAN, reverse);
    }

    @Override
    public void load(PersistentDataContainer data) {
        reverse = data.getOrDefault(REVERSE, PersistentDataType.BOOLEAN, false);
        super.load(data);
    }

    @Override
    public String detail() {
        if (contraption == null) return "Build sails on its front, then right-click with an empty hand";
        if (sails < MIN_SAILS) return "Needs at least " + MIN_SAILS + " sails (or wool), has " + sails;
        return sails + " sails, " + contraption.size() + " blocks";
    }
}
