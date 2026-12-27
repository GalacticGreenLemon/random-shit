package dev.kinetic.machine;

import dev.kinetic.item.KItem;
import dev.kinetic.machine.impl.Basin;
import dev.kinetic.machine.impl.ItemVault;
import dev.kinetic.machine.impl.MechanicalArm;
import dev.kinetic.machine.impl.Chassis;
import dev.kinetic.machine.impl.Clutch;
import dev.kinetic.machine.impl.CartAssembler;
import dev.kinetic.machine.impl.Conveyor;
import dev.kinetic.machine.impl.CrushingWheel;
import dev.kinetic.machine.impl.LargeWaterWheel;
import dev.kinetic.machine.impl.Funnel;
import dev.kinetic.machine.impl.GantryCarriage;
import dev.kinetic.machine.impl.GantryShaft;
import dev.kinetic.machine.impl.MechanicalPiston;
import dev.kinetic.machine.impl.PistonPole;
import dev.kinetic.machine.impl.RopePulley;
import dev.kinetic.machine.impl.Gauge;
import dev.kinetic.machine.impl.Gearshift;
import dev.kinetic.machine.impl.Saw;
import dev.kinetic.machine.impl.Deployer;
import dev.kinetic.machine.impl.Depot;
import dev.kinetic.machine.impl.Drill;
import dev.kinetic.machine.impl.Fan;
import dev.kinetic.machine.impl.Gearbox;
import dev.kinetic.machine.impl.HandCrank;
import dev.kinetic.machine.impl.Harvester;
import dev.kinetic.machine.impl.InfiniteMotor;
import dev.kinetic.machine.impl.MechanicalBearing;
import dev.kinetic.machine.impl.Mill;
import dev.kinetic.machine.impl.Mixer;
import dev.kinetic.machine.impl.Press;
import dev.kinetic.machine.impl.Sail;
import dev.kinetic.machine.impl.Shaft;
import dev.kinetic.machine.impl.WaterWheel;
import dev.kinetic.machine.impl.Windmill;
import dev.kinetic.util.Pos;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public enum MachineType {
    SHAFT(KItem.SHAFT, OrientKind.AXIS, Material.IRON_BLOCK, 8, (m, p) -> new Shaft(m, p, CogKind.NONE)),
    COGWHEEL(KItem.COGWHEEL, OrientKind.AXIS, Material.SPRUCE_PLANKS, 10, (m, p) -> new Shaft(m, p, CogKind.SMALL)),
    LARGE_COGWHEEL(KItem.LARGE_COGWHEEL, OrientKind.AXIS, Material.SPRUCE_PLANKS, 14, (m, p) -> new Shaft(m, p, CogKind.LARGE)),
    GEARBOX(KItem.GEARBOX, OrientKind.NONE, Material.SPRUCE_PLANKS, 16, Gearbox::new),
    CLUTCH(KItem.CLUTCH, OrientKind.AXIS, Material.SPRUCE_PLANKS, 14, Clutch::new),
    GEARSHIFT(KItem.GEARSHIFT, OrientKind.AXIS, Material.SPRUCE_PLANKS, 14, Gearshift::new),
    SPEEDOMETER(KItem.SPEEDOMETER, OrientKind.AXIS_HORIZONTAL, Material.SPRUCE_PLANKS, 12, (m, p) -> new Gauge(m, p, false)),
    STRESSOMETER(KItem.STRESSOMETER, OrientKind.AXIS_HORIZONTAL, Material.SPRUCE_PLANKS, 12, (m, p) -> new Gauge(m, p, true)),
    HAND_CRANK(KItem.HAND_CRANK, OrientKind.FACING, Material.SPRUCE_PLANKS, 8, HandCrank::new),
    WATER_WHEEL(KItem.WATER_WHEEL, OrientKind.AXIS, Material.SPRUCE_PLANKS, 14, WaterWheel::new),
    LARGE_WATER_WHEEL(KItem.LARGE_WATER_WHEEL, OrientKind.AXIS, Material.SPRUCE_PLANKS, 20, LargeWaterWheel::new),
    WINDMILL(KItem.WINDMILL, OrientKind.FACING, Material.SPRUCE_PLANKS, 16, Windmill::new),
    MECHANICAL_BEARING(KItem.MECHANICAL_BEARING, OrientKind.FACING, Material.ANDESITE, 16, MechanicalBearing::new),
    SAIL(KItem.SAIL, OrientKind.FACING, Material.WHITE_WOOL, 6, Sail::new),
    INFINITE_MOTOR(KItem.INFINITE_MOTOR, OrientKind.FACING_INTO, Material.IRON_BLOCK, 20, InfiniteMotor::new),
    CRUSHING_WHEEL(KItem.CRUSHING_WHEEL, OrientKind.AXIS_HORIZONTAL, Material.POLISHED_ANDESITE, 18, CrushingWheel::new),
    MILL(KItem.MILL, OrientKind.AXIS_Y, Material.ANDESITE, 18, Mill::new),
    PRESS(KItem.PRESS, OrientKind.AXIS_HORIZONTAL, Material.IRON_BLOCK, 20, Press::new),
    DRILL(KItem.DRILL, OrientKind.FACING, Material.IRON_BLOCK, 18, Drill::new),
    SAW(KItem.SAW, OrientKind.FACING, Material.IRON_BLOCK, 18, Saw::new),
    FAN(KItem.FAN, OrientKind.FACING, Material.COPPER_BLOCK, 16, Fan::new),
    CONVEYOR(KItem.CONVEYOR, OrientKind.PLAYER_HORIZONTAL, Material.BLACK_WOOL, 10, Conveyor::new, Shape.LOW),
    DEPOT(KItem.DEPOT, OrientKind.NONE, Material.SMOOTH_STONE, 10, Depot::new, Shape.LOW),
    BASIN(KItem.BASIN, OrientKind.NONE, Material.ANDESITE, 10, Basin::new, Shape.LOW),
    MIXER(KItem.MIXER, OrientKind.AXIS_Y, Material.ANDESITE, 18, Mixer::new),
    DEPLOYER(KItem.DEPLOYER, OrientKind.FACING, Material.ANDESITE, 16, Deployer::new),
    HARVESTER(KItem.HARVESTER, OrientKind.FACING, Material.IRON_BLOCK, 10, Harvester::new),
    FUNNEL(KItem.FUNNEL, OrientKind.FACING, Material.ANDESITE, 8, Funnel::new),
    MECHANICAL_ARM(KItem.MECHANICAL_ARM, OrientKind.NONE, Material.ANDESITE, 12, MechanicalArm::new, Shape.LOW),
    ITEM_VAULT(KItem.ITEM_VAULT, OrientKind.NONE, Material.IRON_BLOCK, 20, ItemVault::new),
    CART_ASSEMBLER(KItem.CART_ASSEMBLER, OrientKind.NONE, Material.IRON_BLOCK, 14, CartAssembler::new),
    MECHANICAL_PISTON(KItem.MECHANICAL_PISTON, OrientKind.FACING, Material.ANDESITE, 16, MechanicalPiston::new),
    PISTON_POLE(KItem.PISTON_POLE, OrientKind.AXIS, Material.IRON_BLOCK, 6, PistonPole::new),
    ROPE_PULLEY(KItem.ROPE_PULLEY, OrientKind.AXIS_HORIZONTAL, Material.SPRUCE_PLANKS, 16, RopePulley::new),
    GANTRY_SHAFT(KItem.GANTRY_SHAFT, OrientKind.AXIS, Material.ANDESITE, 10, GantryShaft::new),
    GANTRY_CARRIAGE(KItem.GANTRY_CARRIAGE, OrientKind.FACING, Material.ANDESITE, 12, GantryCarriage::new),
    CHASSIS(KItem.CHASSIS, OrientKind.NONE, Material.SPRUCE_PLANKS, 10, Chassis::new);

    /** The invisible block that gives a machine its collision. */
    public enum Shape {
        /** A barrier: full block, unbreakable in survival (mining is simulated). */
        FULL,
        /**
         * A petrified oak slab, which the resource pack draws as nothing: half a
         * block tall, so items and players sit inside the machine's block space
         * (a press directly above can reach them). The slab never generates and
         * can't be obtained in survival, so hiding it costs nothing.
         */
        LOW;

        public Material material() {
            return this == FULL ? Material.BARRIER : Material.PETRIFIED_OAK_SLAB;
        }

        public BlockData blockData() {
            return this == FULL ? Material.BARRIER.createBlockData()
                    : Material.PETRIFIED_OAK_SLAB.createBlockData("[type=bottom,waterlogged=false]");
        }

        public static boolean isMachineBlock(Material m) {
            return m == Material.BARRIER || m == Material.PETRIFIED_OAK_SLAB;
        }
    }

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
    private final Shape shape;

    MachineType(KItem item, OrientKind orient, Material particle, int breakTicks, Factory factory) {
        this(item, orient, particle, breakTicks, factory, Shape.FULL);
    }

    MachineType(KItem item, OrientKind orient, Material particle, int breakTicks, Factory factory, Shape shape) {
        this.item = item;
        this.orient = orient;
        this.particle = particle;
        this.breakTicks = breakTicks;
        this.factory = factory;
        this.shape = shape;
    }

    public Shape shape() {
        return shape;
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
