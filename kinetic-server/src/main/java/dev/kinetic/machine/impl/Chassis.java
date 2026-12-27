package dev.kinetic.machine.impl;

import dev.kinetic.contraption.BlockRotation;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import dev.kinetic.util.Text;
import org.bukkit.Axis;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.joml.Quaternionf;

/**
 * A frame block for moving builds. Each sticky side pulls along the row of
 * blocks touching it, as many as its reach; chassis side by side always hold
 * together. The bottom starts out not sticky, so a door doesn't take the floor.
 */
public class Chassis extends Machine {
    public static final int MAX_REACH = 8;
    private static final NamespacedKey SETTINGS = new NamespacedKey("kinetic", "chassis");
    private static final int REACH_SHIFT = 6;
    private static final int DEFAULT = 1 << REACH_SHIFT | 0b111111 & ~bit(BlockFace.DOWN);

    /** One bit per sticky side (in {@link Orient#SIX} order), then the reach. */
    private int settings = DEFAULT;

    public Chassis(MachineManager manager, Pos pos) {
        super(manager, MachineType.CHASSIS, pos);
    }

    private static int bit(BlockFace side) {
        return 1 << Orient.SIX.indexOf(side);
    }

    public int settings() {
        return settings;
    }

    public void setSettings(int settings) {
        int reach = Math.clamp(settings >> REACH_SHIFT, 1, MAX_REACH);
        this.settings = settings & 0b111111 | reach << REACH_SHIFT;
    }

    /** {@code settings} with the sides turned along with a build. */
    public static int rotate(int settings, Axis axis, int quarters) {
        int out = settings >> REACH_SHIFT << REACH_SHIFT;
        for (BlockFace f : Orient.SIX) if ((settings & bit(f)) != 0) out |= bit(BlockRotation.rotate(f, axis, quarters));
        return out;
    }

    public boolean sticky(BlockFace side) {
        return (settings & bit(side)) != 0;
    }

    /** How many blocks in a row each sticky side pulls along. */
    public int reach() {
        return settings >> REACH_SHIFT;
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return false;
    }

    @Override
    public boolean isKinetic() {
        return false;
    }

    /** The wrench steps the reach; there's nothing to turn. */
    @Override
    public boolean rotate() {
        setSettings(settings & 0b111111 | reach() % MAX_REACH + 1 << REACH_SHIFT);
        return true;
    }

    /** An empty hand switches the side clicked, or the opposite one when sneaking (to get at a side that's covered). */
    @Override
    public boolean onUse(Player player, ItemStack hand, boolean sneaking) {
        if (!hand.isEmpty()) return false;
        BlockFace side = player.getTargetBlockFace(6);
        if (side == null) return false;
        if (sneaking) side = side.getOppositeFace();
        settings ^= bit(side);
        spawnVisuals();
        manager.markChunkDirty(pos);
        player.sendActionBar(Text.info("Chassis: " + side.name().toLowerCase(java.util.Locale.ROOT) + " side "
                + (sticky(side) ? "sticky" : "not sticky")));
        world().playSound(center(), sticky(side) ? Sound.BLOCK_SLIME_BLOCK_PLACE : Sound.BLOCK_SLIME_BLOCK_BREAK, 0.7f, 1f);
        return true;
    }

    /** A chassis placed next to others starts out set up like them. */
    @Override
    public void onPlacedBy(Player player) {
        for (BlockFace f : Orient.SIX) {
            if (manager.at(pos.rel(f)) instanceof Chassis next) {
                settings = next.settings;
                return;
            }
        }
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("chassis_" + (settings & 0b111111), new Quaternionf(), false));
    }

    @Override
    public void save(PersistentDataContainer data) {
        data.set(SETTINGS, PersistentDataType.INTEGER, settings);
    }

    @Override
    public void load(PersistentDataContainer data) {
        setSettings(data.getOrDefault(SETTINGS, PersistentDataType.INTEGER, DEFAULT));
    }

    @Override
    public String detail() {
        return "Reach " + reach() + (reach() == 1 ? " block" : " blocks") + ". Right-click: more reach. Empty hand: sticky sides";
    }
}
