package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.Arrays;

/** Admin source with unlimited stress capacity and adjustable speed. */
public class InfiniteMotor extends Machine {
    private static final NamespacedKey SPEED = new NamespacedKey("kinetic", "speed");
    private static final int[] STEPS = {-256, -192, -128, -96, -64, -48, -32, -16, 0, 16, 32, 48, 64, 96, 128, 192, 256};
    private int rpm = 32;

    public InfiniteMotor(MachineManager manager, Pos pos) {
        super(manager, MachineType.INFINITE_MOTOR, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return face == facing;
    }

    @Override
    public double generatedSpeed() {
        return rpm * Orient.sign(facing);
    }

    @Override
    public double capacityPerRpm() {
        return 1_000_000;
    }

    @Override
    public boolean onUse(Player player, ItemStack hand, boolean sneaking) {
        int i = Arrays.binarySearch(STEPS, rpm);
        if (i < 0) i = -i - 1;
        rpm = STEPS[Math.max(0, Math.min(STEPS.length - 1, i + (sneaking ? -1 : 1)))];
        manager.markDirty(this);
        manager.markChunkDirty(pos);
        player.sendActionBar(Component.text("Motor speed: " + rpm + " RPM"));
        world().playSound(center(), Sound.UI_BUTTON_CLICK, 0.4f, 1.2f);
        return true;
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("infinite_motor_body", Orient.facing(facing), false));
        parts.add(new DisplayPart("infinite_motor_shaft", Orient.facing(facing), true));
    }

    @Override
    public void save(PersistentDataContainer data) {
        data.set(SPEED, PersistentDataType.INTEGER, rpm);
    }

    @Override
    public void load(PersistentDataContainer data) {
        rpm = data.getOrDefault(SPEED, PersistentDataType.INTEGER, 32);
    }
}
