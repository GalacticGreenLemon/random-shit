package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.machine.Network;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import dev.kinetic.util.Text;
import org.bukkit.Axis;
import org.bukkit.block.BlockFace;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A shaft with a dial on each side: the speedometer shows how fast it turns,
 * the stressometer how much of the network's capacity is used.
 */
public class Gauge extends Machine {
    private final boolean stress;
    private DisplayPart front;
    private DisplayPart back;
    private float shown = Float.NaN;

    public Gauge(MachineManager manager, Pos pos, boolean stress) {
        super(manager, stress ? MachineType.STRESSOMETER : MachineType.SPEEDOMETER, pos);
        this.stress = stress;
        axis = Axis.X;
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return Orient.axisOf(face) == axis;
    }

    /** 0 to 1 along the dial. */
    private float reading() {
        if (stress) {
            Network n = network();
            if (n == null || n.capacity() <= 0) return 0;
            return (float) Math.min(1, n.usage() / n.capacity());
        }
        return (float) Math.min(1, Math.abs(speed) / 256.0);
    }

    private Quaternionf bodyOrient() {
        return axis == Axis.X ? new Quaternionf() : new Quaternionf().rotationY((float) Math.toRadians(90));
    }

    @Override
    public void tick(long tick) {
        if ((tick + pos.hashCode()) % 10 != 0) return;
        float value = reading();
        if (!Float.isNaN(shown) && Math.abs(value - shown) < 0.004f) return;
        shown = value;
        pointNeedles(value, 10);
    }

    private void pointNeedles(float value, int ticks) {
        if (front == null) return;
        // Sweeps clockwise (as you look at the dial) from bottom-left to bottom-right.
        float angle = -135 + 270 * value;
        Vector3f normal = bodyOrient().transform(new Vector3f(0, 0, 1));
        front.rotate(normal, angle, ticks);
        back.rotate(normal, -angle, ticks);
    }

    @Override
    protected void createParts() {
        Quaternionf o = bodyOrient();
        parts.add(new DisplayPart(stress ? "stressometer_body" : "speedometer_body", o, false));
        parts.add(new DisplayPart("shaft", Orient.alongAxis(axis), true));
        front = new DisplayPart("gauge_needle", o, false);
        back = new DisplayPart("gauge_needle", new Quaternionf(o).rotateY((float) Math.PI), false);
        parts.add(front);
        parts.add(back);
    }

    @Override
    public void spawnVisuals() {
        super.spawnVisuals();
        shown = reading();
        pointNeedles(shown, 0);
    }

    @Override
    public String detail() {
        if (!stress) return "Reads " + Text.rpm(speed);
        Network n = network();
        if (n == null || n.capacity() <= 0) return "No stress capacity";
        return "Reads " + Math.round(100 * n.usage() / n.capacity()) + "% of capacity";
    }
}
