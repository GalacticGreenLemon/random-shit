package dev.kinetic.machine;

import dev.kinetic.item.KItem;
import dev.kinetic.machine.impl.Conveyor;
import dev.kinetic.machine.impl.Drill;
import dev.kinetic.machine.impl.Fan;
import dev.kinetic.machine.impl.Gearbox;
import dev.kinetic.machine.impl.HandCrank;
import dev.kinetic.machine.impl.InfiniteMotor;
import dev.kinetic.machine.impl.Mill;
import dev.kinetic.machine.impl.Press;
import dev.kinetic.machine.impl.Shaft;
import dev.kinetic.machine.impl.WaterWheel;
import dev.kinetic.machine.impl.Windmill;
import dev.kinetic.util.Pos;
import org.bukkit.Material;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public enum MachineType {
    SHAFT(KItem.SHAFT, OrientKind.AXIS, Material.IRON_BLOCK, 8, (m, p) -> new Shaft(m, p, CogKind.NONE)),
    COGWHEEL(KItem.COGWHEEL, OrientKind.AXIS, Material.SPRUCE_PLANKS, 10, (m, p) -> new Shaft(m, p, CogKind.SMALL)),
    LARGE_COGWHEEL(KItem.LARGE_COGWHEEL, OrientKind.AXIS, Material.SPRUCE_PLANKS, 14, (m, p) -> new Shaft(m, p, CogKind.LARGE)),
    GEARBOX(KItem.GEARBOX, OrientKind.NONE, Material.SPRUCE_PLANKS, 16, Gearbox::new),
    HAND_CRANK(KItem.HAND_CRANK, OrientKind.FACING, Material.SPRUCE_PLANKS, 8, HandCrank::new),
    WATER_WHEEL(KItem.WATER_WHEEL, OrientKind.AXIS_HORIZONTAL, Material.SPRUCE_PLANKS, 14, WaterWheel::new),
    WINDMILL(KItem.WINDMILL, OrientKind.FACING_HORIZONTAL, Material.WHITE_WOOL, 16, Windmill::new),
    INFINITE_MOTOR(KItem.INFINITE_MOTOR, OrientKind.FACING_INTO, Material.IRON_BLOCK, 20, InfiniteMotor::new),
    MILL(KItem.MILL, OrientKind.AXIS_Y, Material.ANDESITE, 18, Mill::new),
    PRESS(KItem.PRESS, OrientKind.AXIS_HORIZONTAL, Material.IRON_BLOCK, 20, Press::new),
    DRILL(KItem.DRILL, OrientKind.FACING, Material.IRON_BLOCK, 18, Drill::new),
    FAN(KItem.FAN, OrientKind.FACING, Material.COPPER_BLOCK, 16, Fan::new),
    CONVEYOR(KItem.CONVEYOR, OrientKind.PLAYER_HORIZONTAL, Material.BLACK_WOOL, 10, Conveyor::new);

    @FunctionalInterface
    public interface Factory {
        Machine create(MachineManager manager, Pos pos);
    }

    private static final Map<KItem, MachineType> BY_ITEM = new HashMap<>();
    private static final Map<String, MachineType> BY_ID = new HashMap<>();

    static {
        for (MachineType t : values()) {
            BY_ITEM.put(t.item, t);
            BY_ID.put(t.id(), t);
        }
    }

    private final KItem item;
    private final OrientKind orient;
    private final Material particle;
    private final int breakTicks;
    private final Factory factory;

    MachineType(KItem item, OrientKind orient, Material particle, int breakTicks, Factory factory) {
        this.item = item;
        this.orient = orient;
        this.particle = particle;
        this.breakTicks = breakTicks;
        this.factory = factory;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public KItem item() {
        return item;
    }

    public OrientKind orient() {
        return orient;
    }

    public Material particle() {
        return particle;
    }

    public int breakTicks() {
        return breakTicks;
    }

    public Machine create(MachineManager manager, Pos pos) {
        return factory.create(manager, pos);
    }

    public static MachineType of(KItem item) {
        return item == null ? null : BY_ITEM.get(item);
    }

    public static MachineType byId(String id) {
        return BY_ID.get(id);
    }
}
