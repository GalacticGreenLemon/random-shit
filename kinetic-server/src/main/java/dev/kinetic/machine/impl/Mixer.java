package dev.kinetic.machine.impl;

import dev.kinetic.item.Mixing;
import dev.kinetic.machine.CogKind;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Pos;
import dev.kinetic.util.Text;
import org.bukkit.Axis;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.inventory.ItemStack;
import org.joml.Quaternionf;

/**
 * Stirs what's in a Basin directly below it into whatever a shapeless crafting
 * recipe makes from it (dyes, concrete powder, books...), one batch at a time.
 * Powered from above, or by cogwheels meshing with its side.
 */
public class Mixer extends Machine {
    /** How far the whisk drops to reach into the basin. */
    private static final float REACH = -0.45f;

    private DisplayPart head;
    private Basin basin;
    private Mixing.Recipe recipe;
    private int seenVersion = -1;
    private double progress;
    private boolean full;
    private boolean lowered;

    public Mixer(MachineManager manager, Pos pos) {
        super(manager, MachineType.MIXER, pos);
        axis = Axis.Y;
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return face == BlockFace.UP;
    }

    @Override
    public CogKind cogKind() {
        return CogKind.SMALL;
    }

    @Override
    public double impactPerRpm() {
        return 4;
    }

    /** Ticks a batch takes at 32 RPM: longer for recipes with more ingredients. */
    private static double work(Mixing.Recipe r) {
        return 32.0 * (30 + 6 * r.ingredients().size());
    }

    @Override
    public void tick(long tick) {
        if (tick % 5 == 0) look();
        if (speed == 0) return; // freezes where it is when the power stops
        if (recipe == null || basin == null) {
            progress = 0;
            lower(false);
            return;
        }
        lower(true);
        if (full) {
            if (tick % 10 == 0 && basin.mix(recipe)) done();
            return;
        }
        progress += Math.abs(speed);
        Location at = basin.center().add(0, 0.15, 0);
        if (tick % 3 == 0 && !basin.inputs().isEmpty()) {
            world().spawnParticle(Particle.ITEM, at, 2, 0.2, 0.05, 0.2, 0.05, basin.inputs().getFirst().asOne());
        }
        if (tick % 10 == 0) world().playSound(at, Sound.BLOCK_COMPOSTER_FILL, 0.25f, 0.7f + (float) Math.random() * 0.2f);
        if (progress >= work(recipe)) {
            if (basin.mix(recipe)) done();
            else full = true;
        }
    }

    private void done() {
        progress = 0;
        full = false;
        world().playSound(basin.center(), Sound.BLOCK_BREWING_STAND_BREW, 0.3f, 1.3f);
        world().spawnParticle(Particle.HAPPY_VILLAGER, basin.center().add(0, 0.3, 0), 4, 0.2, 0.1, 0.2, 0);
        look();
    }

    /** Finds the basin below and what its contents make; only re-reads the recipes when they change. */
    private void look() {
        Basin below = manager.at(pos.rel(BlockFace.DOWN)) instanceof Basin b ? b : null;
        if (below != basin) {
            basin = below;
            seenVersion = -1;
        }
        if (basin == null) {
            recipe = null;
            return;
        }
        if (basin.version() == seenVersion) return;
        seenVersion = basin.version();
        Mixing.Recipe next = basin.inputs().isEmpty() ? null : Mixing.find(basin.inputs());
        if (next == null || recipe == null || !next.result().isSimilar(recipe.result())) {
            progress = 0;
            full = false;
        }
        recipe = next;
    }

    /** Moves the whisk down into the basin or back up (the move rides along with the next spin step). */
    private void lower(boolean down) {
        if (down == lowered || head == null) return;
        lowered = down;
        head.offset(0, down ? REACH : 0, 0);
    }

    @Override
    protected void createParts() {
        parts.add(new DisplayPart("mixer_body", new Quaternionf(), false));
        head = new DisplayPart("mixer_head", new Quaternionf(), true).offset(0, lowered ? REACH : 0, 0);
        parts.add(head);
    }

    @Override
    public String detail() {
        if (!(manager.at(pos.rel(BlockFace.DOWN)) instanceof Basin b)) return "Needs a Basin directly below it";
        if (b.inputs().isEmpty()) return "Waiting for items in the basin";
        if (recipe == null) return "Nothing to make from what's in the basin";
        String name = Text.itemName(recipe.result());
        if (full) return "Basin is full: take out the finished " + name;
        if (speed == 0) return "Ready to make " + name;
        int pct = (int) Math.min(99, progress * 100 / work(recipe));
        return "Mixing " + name + " (" + pct + "%)";
    }
}
