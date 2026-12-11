package dev.kinetic.machine.impl;

import dev.kinetic.contraption.Contraption;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.machine.Network;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/**
 * Turns the blocks built on its front face. Right-click with an empty hand to
 * assemble them into a contraption (they leave the world and start turning
 * with the bearing) and again to put them back.
 */
public abstract class Bearing extends Machine {
    private static final NamespacedKey BLOCKS = new NamespacedKey("kinetic", "blocks");
    private static final NamespacedKey ANGLE = new NamespacedKey("kinetic", "angle");

    protected Contraption contraption;
    /** How far the front plate (and the contraption) has turned, in degrees. */
    protected double rot;
    private final String model;

    protected Bearing(MachineManager manager, MachineType type, Pos pos, String model) {
        super(manager, type, pos);
        this.model = model;
        setFacing(BlockFace.UP);
    }

    public boolean assembled() {
        return contraption != null;
    }

    /** The assembled build, or null. */
    public Contraption contraption() {
        return contraption;
    }

    public double rot() {
        return rot;
    }

    /** Takes an already-assembled build (one a minecart brought) and keeps it turning. */
    public void attach(Contraption c, double angle) {
        if (contraption != null) disassemble();
        contraption = c;
        rot = angle;
        c.spawn(center(), rot);
        applySpin(rot, 0);
        onAssemblyChanged();
        manager.markDirty(this);
        manager.markChunkDirty(pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return face == facing.getOppositeFace();
    }

    @Override
    public double angle() {
        return rot;
    }

    @Override
    public boolean rotate() {
        return !assembled() && super.rotate();
    }

    @Override
    public void tick(long tick) {
        if (speed != 0) rot = (rot + speed * Network.DEGREES_PER_TICK_PER_RPM) % 360000;
    }

    // ---------------------------------------------------------------- assembly

    private int maxBlocks() {
        return Math.max(1, manager.plugin().getConfig().getInt("contraptions.max-blocks", 256));
    }

    @Override
    public boolean onUse(Player player, ItemStack hand, boolean sneaking) {
        if (!hand.getType().isAir()) return false;
        if (sneaking) return onSneakUse(player);
        if (assembled()) {
            disassemble();
            player.sendActionBar(Component.text("Stopped: the blocks are back in place", NamedTextColor.GRAY));
            return true;
        }
        Contraption.Result r = Contraption.assemble(manager, block(), facing, maxBlocks(), player);
        if (r.error() != null) {
            player.sendActionBar(Component.text(r.error(), NamedTextColor.RED));
            world().playSound(center(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.6f);
            return true;
        }
        contraption = r.contraption();
        rot = 0;
        contraption.spawn(center(), 0);
        applySpin(0, 0);
        onAssemblyChanged();
        manager.markDirty(this);
        manager.markChunkDirty(pos);
        world().playSound(center(), Sound.BLOCK_PISTON_EXTEND, 0.6f, 1.2f);
        player.sendActionBar(Component.text("Assembled " + contraption.size() + " blocks. "
                + "Right-click again to stop.", NamedTextColor.GRAY));
        return true;
    }

    /** Sneak + right-click with an empty hand. */
    protected boolean onSneakUse(Player player) {
        return false;
    }

    /** Puts the blocks back in the world (nearest quarter turn). */
    public void disassemble() {
        if (contraption == null) return;
        contraption.disassemble(manager, block(), rot);
        contraption = null;
        rot = Math.round(rot / 90.0) * 90.0;
        applySpin(rot, 0);
        onAssemblyChanged();
        manager.markDirty(this);
        manager.markChunkDirty(pos);
        world().playSound(center(), Sound.BLOCK_PISTON_CONTRACT, 0.6f, 1.2f);
    }

    protected void onAssemblyChanged() {
    }

    @Override
    public void onRemoved() {
        disassemble();
    }

    // ----------------------------------------------------------------- visuals

    @Override
    protected void createParts() {
        parts.add(new DisplayPart(model + "_base", Orient.facing(facing), false));
        parts.add(new DisplayPart(model + "_plate", Orient.facing(facing), true));
    }

    @Override
    public void spawnVisuals() {
        super.spawnVisuals();
        if (contraption != null) contraption.spawn(center(), rot);
    }

    @Override
    public void despawnVisuals() {
        super.despawnVisuals();
        if (contraption != null) contraption.despawn();
    }

    @Override
    public boolean visualsValid() {
        return super.visualsValid() && (contraption == null || contraption.visualsValid());
    }

    @Override
    protected void applySpin(double angle, int ticks) {
        super.applySpin(angle, ticks);
        if (contraption != null) contraption.rotate(angle, ticks);
    }

    @Override
    protected double maxVisualStep() {
        return contraption == null ? 90 : 12;
    }

    @Override
    protected int minVisualInterval() {
        return contraption != null && contraption.size() > 96 ? 2 : 1;
    }

    // ------------------------------------------------------------- persistence

    @Override
    public void save(PersistentDataContainer data) {
        data.set(ANGLE, PersistentDataType.DOUBLE, rot);
        if (contraption != null) data.set(BLOCKS, PersistentDataType.LIST.strings(), contraption.serialize());
        else data.remove(BLOCKS);
    }

    @Override
    public void load(PersistentDataContainer data) {
        rot = data.getOrDefault(ANGLE, PersistentDataType.DOUBLE, 0.0);
        List<String> blocks = data.get(BLOCKS, PersistentDataType.LIST.strings());
        contraption = blocks == null || blocks.isEmpty() ? null : Contraption.deserialize(axis, blocks);
        onAssemblyChanged();
    }

    @Override
    public String detail() {
        if (contraption == null) return "Right-click with an empty hand to assemble what's built on its front";
        return contraption.size() + " blocks attached";
    }
}
