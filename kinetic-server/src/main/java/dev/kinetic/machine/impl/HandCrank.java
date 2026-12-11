package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Player-powered source: each right-click keeps it turning for a second. */
public class HandCrank extends Machine {
    private static final double RPM = 32;
    private int turnTicks;
    private int direction = 1;

    public HandCrank(MachineManager manager, Pos pos) {
        super(manager, MachineType.HAND_CRANK, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return face == facing.getOppositeFace();
    }

    @Override
    public double generatedSpeed() {
        return turnTicks > 0 ? RPM * direction : 0;
    }

    @Override
    public double capacityPerRpm() {
        return 8;
    }

    @Override
    public boolean onUse(Player player, ItemStack hand, boolean sneaking) {
        int dir = sneaking ? -1 : 1;
        boolean changed = turnTicks == 0 || dir != direction;
        direction = dir;
        turnTicks = 22;
        player.setExhaustion(player.getExhaustion() + 0.05f);
        if (changed) manager.markDirty(this);
        world().playSound(center(), Sound.BLOCK_WOODEN_BUTTON_CLICK_ON, 0.4f, 0.8f + (float) Math.random() * 0.2f);
        return true;
    }

    @Override
    public void tick(long tick) {
        if (turnTicks > 0 && --turnTicks == 0) manager.markDirty(this);
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("hand_crank_base", Orient.facing(facing), false));
        parts.add(new DisplayPart("hand_crank_handle", Orient.facing(facing), true));
    }
}
