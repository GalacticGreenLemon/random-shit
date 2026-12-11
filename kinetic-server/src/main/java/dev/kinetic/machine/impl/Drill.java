package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;

/** Mines the block in front of it, faster the faster it spins. */
public class Drill extends Machine {
    private static final ItemStack TOOL = new ItemStack(Material.IRON_PICKAXE);

    private Block target;
    private Material targetType;
    private double progress;
    private int lastStage = -1;

    public Drill(MachineManager manager, Pos pos) {
        super(manager, MachineType.DRILL, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return face == facing.getOppositeFace();
    }

    @Override
    public double impactPerRpm() {
        return 4;
    }

    @Override
    protected void onSpeedChanged(double oldSpeed) {
        if (speed == 0) reset();
    }

    @Override
    public void tick(long tick) {
        if (speed == 0) return;
        Block front = block().getRelative(facing);
        if (tick % 10 == 0) hurtEntities(front);
        if (!minable(front)) {
            reset();
            return;
        }
        if (!front.equals(target) || front.getType() != targetType) {
            reset();
            target = front;
            targetType = front.getType();
        }
        float hardness = front.getType().getHardness();
        double required = Math.max(4, hardness * 30 + 10) * 32;
        progress += Math.abs(speed);
        if (progress >= required) {
            sendStage(front, -1);
            front.breakNaturally(TOOL, true, true);
            target = null;
            progress = 0;
            lastStage = -1;
            return;
        }
        int stage = (int) (progress / required * 10);
        if (stage != lastStage) sendStage(front, stage);
        lastStage = stage;
    }

    private boolean minable(Block b) {
        Material m = b.getType();
        if (m.isAir() || b.isLiquid() || m.getHardness() < 0) return false;
        return manager.at(b) == null;
    }

    private void hurtEntities(Block front) {
        BoundingBox box = BoundingBox.of(front);
        for (Entity e : world().getNearbyEntities(box, e -> e instanceof LivingEntity)) {
            if (e instanceof Player p && (p.getGameMode().isInvulnerable())) continue;
            ((LivingEntity) e).damage(2.0);
        }
    }

    private void sendStage(Block b, int stage) {
        float progress = stage < 0 ? 0 : Math.min(0.99f, (stage + 1) / 10f);
        int sourceId = -(1000 + (pos.hashCode() & 0xFFFFF));
        for (Player p : world().getPlayers()) {
            if (p.getLocation().distanceSquared(b.getLocation()) < 64 * 64) {
                p.sendBlockDamage(b.getLocation(), progress, sourceId);
            }
        }
    }

    private void reset() {
        if (target != null && lastStage >= 0) sendStage(target, -1);
        target = null;
        targetType = null;
        progress = 0;
        lastStage = -1;
    }

    @Override
    public void onRemoved() {
        reset();
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("drill_body", Orient.facing(facing), false));
        parts.add(new DisplayPart("drill_head", Orient.facing(facing), true));
    }
}
