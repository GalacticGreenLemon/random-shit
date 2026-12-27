package dev.kinetic.ponder;

import dev.kinetic.item.Guide;
import dev.kinetic.item.KItem;
import dev.kinetic.machine.MachineType;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;

import java.util.List;
import java.util.function.Supplier;

import static dev.kinetic.machine.MachineType.*;
import static dev.kinetic.ponder.Scene.v;
import static org.bukkit.block.BlockFace.*;

/** The scripts. Each builds a fresh scene when it's asked for. */
final class Scenes {
    private Scenes() {
    }

    static Scene forItem(KItem item) {
        Supplier<Scene> s = switch (item) {
            case SHAFT -> Scenes::rotation;
            case COGWHEEL -> Scenes::cogwheel;
            case LARGE_COGWHEEL -> Scenes::largeCogwheel;
            case GEARBOX -> Scenes::gearbox;
            case CLUTCH -> () -> redstoneShaft(false);
            case GEARSHIFT -> () -> redstoneShaft(true);
            case HAND_CRANK -> Scenes::handCrank;
            case WATER_WHEEL -> () -> waterWheel(false);
            case LARGE_WATER_WHEEL -> () -> waterWheel(true);
            case WINDMILL, SAIL -> Scenes::windmill;
            case MECHANICAL_BEARING -> Scenes::bearing;
            case MILL -> Scenes::mill;
            case CRUSHING_WHEEL -> Scenes::crushing;
            case PRESS, DEPOT, IRON_SHEET, COPPER_SHEET, GOLD_SHEET -> Scenes::press;
            case SAW -> Scenes::saw;
            case FAN -> Scenes::fan;
            case BASIN, MIXER -> Scenes::mixer;
            case DEPLOYER -> Scenes::deployer;
            case DRILL -> Scenes::drill;
            case CONVEYOR -> Scenes::belt;
            case FUNNEL -> Scenes::funnel;
            case MECHANICAL_ARM -> Scenes::arm;
            case ITEM_VAULT -> Scenes::vault;
            case CART_ASSEMBLER -> Scenes::cart;
            case HARVESTER -> Scenes::harvester;
            case MECHANICAL_PISTON, PISTON_POLE, SUPER_GLUE -> Scenes::piston;
            case CHASSIS -> Scenes::chassis;
            case ROPE_PULLEY -> Scenes::pulley;
            case GANTRY_SHAFT, GANTRY_CARRIAGE -> Scenes::gantry;
            default -> null;
        };
        return s != null ? s.get() : generic(item);
    }

    /** Every item gets at least this: the machine (or item) on a stage, and its guide text. */
    private static Scene generic(KItem item) {
        List<String> text = Guide.text(item);
        MachineType type = MachineType.of(item);
        Scene s = new Scene(item.displayName(), 3, 3).floor();
        if (type != null) {
            BlockFace f = switch (type.orient()) {
                case FACING, FACING_INTO -> SOUTH;
                case AXIS, AXIS_HORIZONTAL, PLAYER_HORIZONTAL -> EAST;
                default -> UP;
            };
            s.place("m", type, 1, 0, 1, f, 24).idle(10);
        } else {
            s.showcase("m", item.stack(), 1.5f, 0.1f, 1.5f).idle(10);
        }
        if (text.isEmpty()) s.say(item.displayName(), 1.5f, 0.8f, 1.5f, 80);
        for (String t : text) s.say(t, 1.5f, 0.8f, 1.5f, 40 + t.length());
        return s.idle(20);
    }

    // ------------------------------------------------------------ the basics

    private static Scene rotation() {
        return new Scene("Rotation", 5, 3).floor()
                .place("crank", HAND_CRANK, 0, 0, 1, WEST)
                .say("Rotation starts at a source, like this Hand Crank.", 0.5f, 0.7f, 1.5f, 60)
                .place("s1", SHAFT, 1, 0, 1, EAST).place("s2", SHAFT, 2, 0, 1, EAST).place("s3", SHAFT, 3, 0, 1, EAST)
                .say("Shafts carry it along in a straight line.", 2.5f, 0.6f, 1.5f, 50)
                .place("drill", DRILL, 4, 0, 1, EAST)
                .spin(32, "crank", "s1", "s2", "s3", "drill")
                .say("Machines use it. This drill turns at 32 RPM, the crank's speed.", 4.5f, 0.8f, 1.5f, 70)
                .glow(true, "drill")
                .say("Every machine also puts stress (SU) on the network.", 4.5f, 0.8f, 1.5f, 60)
                .glow(false, "drill").glow(true, "crank")
                .say("Sources carry only so much. Ask for more and the whole network stops.", 0.5f, 0.7f, 1.5f, 80)
                .glow(false, "crank")
                .say("Hold a Wrench and look at a machine to read its speed and stress.", 2.5f, 0.6f, 1.5f, 70)
                .idle(20);
    }

    private static Scene cogwheel() {
        return new Scene("Cogwheel", 5, 3).floor()
                .place("a", COGWHEEL, 1, 0, 1, UP).place("b", COGWHEEL, 2, 0, 1, UP).place("c", COGWHEEL, 3, 0, 1, UP)
                .say("Cogwheels side by side, on parallel axles, mesh.", 2.5f, 0.6f, 1.5f, 50)
                .spin(24, "a", "c").spin(-24, "b")
                .say("Each one turns the opposite way to its neighbour.", 2.5f, 0.6f, 1.5f, 60)
                .glow(true, "a", "c")
                .say("So every other one turns the same way.", 1.5f, 0.6f, 1.5f, 50)
                .glow(false, "a", "c")
                .say("A cogwheel is also a shaft: rotation passes straight through it too.", 2.5f, 0.6f, 1.5f, 70)
                .idle(20);
    }

    private static Scene largeCogwheel() {
        return new Scene("Large Cogwheel", 5, 5).floor()
                .place("big", LARGE_COGWHEEL, 2, 0, 2, UP)
                .place("small", COGWHEEL, 3, 0, 3, UP)
                .say("A small cogwheel meshes with a large one on the diagonal.", 3.5f, 0.6f, 3.5f, 60)
                .spin(12, "big").spin(-24, "small")
                .say("The small one turns twice as fast: 12 RPM becomes 24.", 3.5f, 0.6f, 3.5f, 70)
                .glow(true, "small")
                .say("Faster costs stress, though: it puts twice the load on what drives it.", 3.5f, 0.6f, 3.5f, 70)
                .glow(false, "small")
                .say("Drive the small one instead to slow down and get the stress back.", 2.5f, 0.6f, 2.5f, 70)
                .idle(20);
    }

    private static Scene gearbox() {
        return new Scene("Gearbox", 5, 5).floor()
                .place("crank", HAND_CRANK, 0, 0, 2, WEST)
                .place("in", SHAFT, 1, 0, 2, EAST)
                .place("box", GEARBOX, 2, 0, 2, UP)
                .say("A Gearbox passes rotation out of all six sides.", 2.5f, 1f, 2.5f, 50)
                .place("east", SHAFT, 3, 0, 2, EAST).place("north", SHAFT, 2, 0, 1, SOUTH).place("south", SHAFT, 2, 0, 3, SOUTH)
                .spin(32, "crank", "in", "north").spin(-32, "east", "south")
                .say("So shaft lines can turn corners.", 2.5f, 0.6f, 3.5f, 50)
                .glow(true, "east")
                .say("Straight through, it turns backwards.", 3.5f, 0.6f, 2.5f, 60)
                .glow(false, "east")
                .idle(20);
    }

    private static Scene redstoneShaft(boolean shift) {
        MachineType type = shift ? GEARSHIFT : CLUTCH;
        Scene s = new Scene(shift ? "Gearshift" : "Clutch", 5, 3).floor()
                .place("crank", HAND_CRANK, 0, 0, 1, WEST)
                .place("s1", SHAFT, 1, 0, 1, EAST)
                .place("rs", type, 2, 0, 1, EAST)
                .place("s2", SHAFT, 3, 0, 1, EAST)
                .place("drill", DRILL, 4, 0, 1, EAST)
                .spin(32, "crank", "s1", "rs", "s2", "drill")
                .say(shift ? "A Gearshift is a shaft with a switch inside." : "A Clutch is a shaft that can let go.", 2.5f, 0.7f, 1.5f, 60)
                .block("power", Material.REDSTONE_BLOCK, 2, 0, 0);
        if (shift) {
            s.spin(-32, "s2", "drill")
                    .say("With a redstone signal, everything past it turns backwards.", 3.5f, 0.6f, 1.5f, 70);
        } else {
            s.spin(0, "s2", "drill")
                    .say("With a redstone signal, everything past it stops.", 3.5f, 0.6f, 1.5f, 70);
        }
        return s.breaks("power").spin(32, "s2", "drill")
                .say("Take the signal away and it turns as before.", 3.5f, 0.6f, 1.5f, 50)
                .idle(20);
    }

    // ------------------------------------------------------------------ power

    private static Scene handCrank() {
        return new Scene("Hand Crank", 4, 3).floor()
                .place("crank", HAND_CRANK, 0, 0, 1, WEST)
                .place("s1", SHAFT, 1, 0, 1, EAST).place("s2", SHAFT, 2, 0, 1, EAST).place("s3", SHAFT, 3, 0, 1, EAST)
                .say("Put a Hand Crank on the end of a shaft.", 0.5f, 0.7f, 1.5f, 50)
                .say("Right-click it to turn it for a few seconds.", 0.5f, 0.7f, 1.5f, 30)
                .spin(32, "crank", "s1", "s2", "s3")
                .idle(20)
                .say("It turns at 32 RPM and can carry 256 SU of stress.", 2.5f, 0.6f, 1.5f, 60)
                .spin(-32, "crank", "s1", "s2", "s3")
                .say("Sneak while you click to turn it the other way.", 0.5f, 0.7f, 1.5f, 60)
                .spin(0, "crank", "s1", "s2", "s3")
                .idle(20);
    }

    private static Scene waterWheel(boolean large) {
        Scene s = new Scene(large ? "Large Water Wheel" : "Water Wheel", 5, 3).floor();
        if (large) {
            s.place("wheel", LARGE_WATER_WHEEL, 2, 1, 1, SOUTH)
                    .say("A Large Water Wheel is three blocks across.", 2.5f, 2.6f, 1.5f, 50)
                    .cube("water", "light_blue_stained_glass", v(3.75f, 0, 1.05f), v(0.8f, 3.6f, 0.9f));
        } else {
            s.place("wheel", WATER_WHEEL, 2, 1, 1, SOUTH)
                    .say("A Water Wheel turns in moving water.", 2.5f, 1.8f, 1.5f, 50)
                    .cube("water", "light_blue_stained_glass", v(3.1f, 0, 1.05f), v(0.7f, 2.6f, 0.9f));
        }
        s.place("shaft", SHAFT, 2, 1, 2, SOUTH)
                .spin(large ? 8 : 16, "wheel", "shaft")
                .say("Send water down (or along) one side of it.", 3.6f, 1.5f, 1.5f, 60)
                .say(large ? "Up to 8 RPM, but very strong: 64 SU of capacity per RPM."
                        : "Up to 16 RPM, with 16 SU of capacity per RPM.", 2.5f, 1.5f, 2.5f, 70)
                .cube("water2", "light_blue_stained_glass", v(large ? 0.45f : 1.2f, 0, 1.05f), v(large ? 0.8f : 0.7f, large ? 3.6f : 2.6f, 0.9f))
                .spin(0, "wheel", "shaft")
                .say("Water on both sides pushes both ways at once, and it stops.", 2.5f, 1.5f, 1.5f, 70)
                .remove("water2")
                .spin(large ? 8 : 16, "wheel", "shaft")
                .say("Placed on the ground, it lies flat: run a current past one side.", 2.5f, 1.5f, 1.5f, 70)
                .idle(20);
        return s;
    }

    private static Scene windmill() {
        Scene s = new Scene("Windmill", 5, 4).scale(0.5f).floor()
                .blocks("post", "stripped_spruce_log", 2, 0, 1, 2, 2, 1)
                .place("bearing", WINDMILL, 2, 3, 1, SOUTH)
                .say("Put a Windmill Bearing on a wall or a tower.", 2.5f, 3.6f, 1.5f, 50)
                .place("shaft", SHAFT, 2, 3, 0, SOUTH)
                .say("Rotation comes out of its back.", 2.5f, 3.6f, 0.5f, 40)
                .block("hub", Material.SPRUCE_PLANKS, 2, 3, 2);
        String[] sails = {"n1", "n2", "e1", "e2", "s1", "s2", "w1", "w2"};
        int[][] at = {{2, 4}, {2, 5}, {3, 3}, {4, 3}, {2, 2}, {2, 1}, {1, 3}, {0, 3}};
        for (int i = 0; i < sails.length; i++) s.place(sails[i], SAIL, at[i][0], at[i][1], 2, SOUTH);
        s.say("Build blades of Sails (or wool) on its front.", 3.5f, 3.6f, 2.5f, 60)
                .say("Then right-click the bearing with an empty hand.", 2.5f, 3.6f, 2.5f, 40)
                .group("rotor", v(2.5f, 3.5f, 2.5f), v(0, 0, 1), "hub", "n1", "n2", "e1", "e2", "s1", "s2", "w1", "w2")
                .turn("rotor", 8).spin(8, "bearing", "shaft")
                .say("The whole build turns in the wind.", 2.5f, 5.6f, 2.5f, 60)
                .say("More sails turn it faster (up to 24 RPM) and carry more stress.", 2.5f, 5.6f, 2.5f, 70)
                .say("It's faster up high and in storms. Sneak + right-click reverses it.", 2.5f, 5.6f, 2.5f, 70)
                .say("Right-click again to stop: the blocks go back down on the nearest quarter turn.", 2.5f, 3.6f, 2.5f, 30)
                .settle("rotor").spin(0, "bearing", "shaft")
                .idle(40);
        return s;
    }

    private static Scene bearing() {
        return new Scene("Mechanical Bearing", 5, 5).floor()
                .blocks("post", "stripped_spruce_log", 1, 0, 2, 1, 1, 2)
                .place("crank", HAND_CRANK, 0, 2, 2, WEST)
                .place("bearing", MECHANICAL_BEARING, 1, 2, 2, EAST)
                .say("A Mechanical Bearing is driven by a shaft from behind.", 1.5f, 2.7f, 2.5f, 50)
                .block("a", Material.SPRUCE_PLANKS, 2, 2, 2)
                .block("b", Material.SPRUCE_PLANKS, 2, 3, 2).block("c", Material.SPRUCE_PLANKS, 2, 1, 2)
                .block("d", Material.SPRUCE_PLANKS, 2, 2, 1).block("e", Material.SPRUCE_PLANKS, 2, 2, 3)
                .block("f", Material.LANTERN, 2, 4, 2)
                .say("Build on its front, then right-click it with an empty hand.", 2.5f, 3.6f, 2.5f, 60)
                .group("build", v(0, 2.5f, 2.5f), v(1, 0, 0), "a", "b", "c", "d", "e", "f")
                .turn("build", 16).spin(16, "crank", "bearing")
                .say("Everything attached turns with it: doors, carousels, turntables.", 2.5f, 3.6f, 2.5f, 70)
                .say("Chests and barrels come along with what's in them.", 2.5f, 3.6f, 2.5f, 50)
                .settle("build").spin(0, "crank", "bearing")
                .say("Right-click again to stop. The blocks go back on the nearest quarter turn.", 2.5f, 3.6f, 2.5f, 70)
                .idle(20);
    }

    // ------------------------------------------------------------- processing

    private static Scene mill() {
        return new Scene("Grinding Mill", 5, 3).floor()
                .place("crank", HAND_CRANK, 0, 0, 1, WEST)
                .place("s", SHAFT, 1, 0, 1, EAST)
                .place("box", GEARBOX, 2, 0, 1, UP)
                .place("v", SHAFT, 2, 1, 1, UP)
                .place("mill", MILL, 2, 2, 1, UP)
                .spin(32, "crank", "s", "v", "mill")
                .say("A Grinding Mill takes power from below, or from a meshing cogwheel.", 2.5f, 2.9f, 1.5f, 70)
                .item("cobble", Material.COBBLESTONE, 2.5f, 4.4f, 1.5f).move("cobble", 2.5f, 3.0f, 1.5f, 10).idle(10)
                .say("Drop items on it, or bring them on a belt.", 2.5f, 3.0f, 1.5f, 30)
                .puff(Particle.CRIT, 2.5f, 3.1f, 1.5f, 6).idle(10).puff(Particle.CRIT, 2.5f, 3.1f, 1.5f, 6).idle(10)
                .remove("cobble")
                .item("gravel", Material.GRAVEL, 2.5f, 3.0f, 1.5f).move("gravel", 3.6f, 0f, 1.6f, 10).sound(Sound.BLOCK_GRAVEL_BREAK, 1f).idle(12)
                .say("Cobblestone grinds into gravel, gravel into sand, ores into extra raw ore, flowers into dye.", 3.6f, 0.3f, 1.6f, 90)
                .say("Results go into a chest, mill or belt next to it, or drop beside it.", 3.6f, 0.3f, 1.6f, 70)
                .idle(20);
    }

    private static Scene crushing() {
        return new Scene("Crushing Wheels", 5, 3).floor()
                .block("chest", "chest[facing=south]", 2, 0, 1)
                .place("w1", CRUSHING_WHEEL, 1, 1, 1, SOUTH)
                .place("w2", CRUSHING_WHEEL, 3, 1, 1, SOUTH)
                .say("Place two Crushing Wheels with a one-block gap.", 2.5f, 2f, 1.5f, 50)
                .spin(-24, "w1").spin(24, "w2")
                .say("Power one. They turn each other, inwards.", 2.5f, 2f, 1.5f, 50)
                .item("ore", Material.IRON_ORE, 2.5f, 3.4f, 1.5f).move("ore", 2.5f, 1.6f, 1.5f, 12).idle(14)
                .sound(Sound.BLOCK_STONE_BREAK, 0.8f).puff(Particle.CRIT, 2.5f, 1.4f, 1.5f, 8)
                .remove("ore")
                .item("r1", Material.RAW_IRON, 2.4f, 1.3f, 1.5f).item("r2", Material.RAW_IRON, 2.6f, 1.3f, 1.5f)
                .move("r1", 2.4f, 0.8f, 1.5f, 8).move("r2", 2.6f, 0.8f, 1.5f, 8).idle(10)
                .remove("r1", "r2")
                .say("Items dropped in the gap come out crushed underneath, into the chest.", 2.5f, 1f, 1.5f, 70)
                .say("Ores give more here than in a mill. Mobs in the gap get hurt.", 2.5f, 1f, 1.5f, 70)
                .idle(20);
    }

    private static Scene press() {
        return new Scene("Power Press", 4, 3).floor()
                .place("depot", DEPOT, 2, 0, 1, UP)
                .say("A Depot holds a stack of items: right-click to put them on.", 2.5f, 0.5f, 1.5f, 60)
                .shows("depot", 1, Material.IRON_INGOT)
                .place("press", PRESS, 2, 1, 1, EAST)
                .place("shaft", SHAFT, 1, 1, 1, EAST).place("crank", HAND_CRANK, 0, 1, 1, WEST)
                .spin(32, "shaft", "crank")
                .say("A Power Press stamps what's right below it: on a depot, a belt or the floor.", 2.5f, 2f, 1.5f, 70)
                .part("press", 1, 0, -0.42f, 0, 8).idle(8)
                .sound(Sound.BLOCK_ANVIL_LAND, 1.4f)
                .shows("depot", 1, KItem.IRON_SHEET.stack())
                .part("press", 1, 0, 0, 0, 8).idle(10)
                .say("Ingots become sheets. Nine nuggets become an ingot.", 2.5f, 0.5f, 1.5f, 60)
                .say("Sheets only come from the press, so build one early.", 2.5f, 2f, 1.5f, 60)
                .idle(20);
    }

    private static Scene saw() {
        return new Scene("Mechanical Saw", 5, 3).scale(0.55f).floor()
                .place("shaft", SHAFT, 0, 0, 1, EAST)
                .place("saw", SAW, 1, 0, 1, EAST)
                .blocks("log", "oak_log", 2, 0, 1, 2, 2, 1)
                .blocks("leaf", "oak_leaves[persistent=true]", 1, 3, 0, 3, 3, 2)
                .block("top", "oak_leaves[persistent=true]", 2, 4, 1)
                .say("A Mechanical Saw facing sideways fells the tree in front of it.", 1.5f, 0.8f, 1.5f, 60)
                .spin(32, "shaft", "saw").idle(20)
                .breaks("log0").idle(3).breaks("log1").idle(3).breaks("log2").idle(3)
                .breaks("leaf0", "leaf1", "leaf2", "leaf3", "leaf4", "leaf5", "leaf6", "leaf7", "leaf8", "top")
                .item("l1", Material.OAK_LOG, 2.5f, 0f, 1.3f).item("l2", Material.OAK_LOG, 2.8f, 0f, 1.7f)
                .item("l3", Material.OAK_LOG, 3.3f, 0f, 1.4f)
                .say("The whole tree comes down. It won't cut logs you built with.", 2.5f, 0.6f, 1.5f, 70)
                .say("It also cuts bamboo, sugar cane, cactus, melons and pumpkins.", 1.5f, 0.8f, 1.5f, 60)
                .remove("l1", "l2", "l3")
                .say("Facing up, it saws logs dropped on it into six planks each.", 1.5f, 0.8f, 1.5f, 60)
                .idle(20);
    }

    private static Scene fan() {
        return new Scene("Industrial Fan", 5, 3).floor()
                .place("fan", FAN, 0, 0, 1, EAST, 32)
                .say("An Industrial Fan blows along the way it faces.", 0.5f, 0.8f, 1.5f, 50)
                .puff(Particle.CLOUD, 1.5f, 0.5f, 1.5f, 3).puff(Particle.CLOUD, 2.5f, 0.5f, 1.5f, 3)
                .say("It pushes items, mobs and players. Turned the other way, it pulls.", 2.5f, 0.6f, 1.5f, 60)
                .block("fire", "campfire[lit=true]", 2, 0, 1)
                .say("Blowing through lava, fire or a lit campfire, it smelts items in the air.", 2.5f, 1f, 1.5f, 60)
                .item("beef", Material.BEEF, 1.3f, 0.8f, 1.5f).move("beef", 2.5f, 1.1f, 1.5f, 14).idle(14)
                .puff(Particle.FLAME, 2.5f, 1.1f, 1.5f, 6).becomes("beef", Material.COOKED_BEEF)
                .move("beef", 4.3f, 0f, 1.5f, 14).idle(20)
                .remove("beef")
                .swap("fire", "light_blue_stained_glass")
                .say("Through water, it washes them: gravel gives flint and iron nuggets.", 2.5f, 1f, 1.5f, 50)
                .item("gravel", Material.GRAVEL, 1.3f, 0.8f, 1.5f).move("gravel", 2.5f, 1.1f, 1.5f, 14).idle(14)
                .puff(Particle.SPLASH, 2.5f, 1.1f, 1.5f, 10).becomes("gravel", Material.FLINT)
                .move("gravel", 4.3f, 0f, 1.5f, 14).idle(30)
                .idle(10);
    }

    private static Scene mixer() {
        return new Scene("Mixer and Basin", 3, 3).scale(0.6f).floor()
                .place("basin", BASIN, 1, 0, 1, UP)
                .say("A Basin holds items. Drop them in, convey them in or right-click them in.", 1.5f, 0.5f, 1.5f, 60)
                .item("red", Material.RED_DYE, 0.2f, 1.6f, 1.5f).move("red", 1.4f, 0.2f, 1.5f, 10)
                .item("yellow", Material.YELLOW_DYE, 2.8f, 1.6f, 1.5f).move("yellow", 1.6f, 0.2f, 1.5f, 10).idle(12)
                .remove("red", "yellow").shows("basin", 1, Material.RED_DYE).shows("basin", 2, Material.YELLOW_DYE)
                .place("mixer", MIXER, 1, 1, 1, UP)
                .place("shaft", SHAFT, 1, 2, 1, UP)
                .place("crank", HAND_CRANK, 1, 3, 1, UP)
                .say("Put a Mechanical Mixer on top, powered from above (or a meshing cogwheel).", 1.5f, 2.1f, 1.5f, 70)
                .spin(32, "mixer", "shaft", "crank")
                .part("mixer", 1, 0, -0.45f, 0, 8).idle(10)
                .sound(Sound.BLOCK_COMPOSTER_FILL, 1f).puff(Particle.HAPPY_VILLAGER, 1.5f, 0.6f, 1.5f, 3).idle(15)
                .sound(Sound.BLOCK_COMPOSTER_FILL, 1.2f).puff(Particle.HAPPY_VILLAGER, 1.5f, 0.6f, 1.5f, 3).idle(15)
                .shows("basin", 1, Material.ORANGE_DYE).shows("basin", 2, Material.ORANGE_DYE)
                .sound(Sound.BLOCK_BREWING_STAND_BREW, 1.4f)
                .part("mixer", 1, 0, 0, 0, 8)
                .say("It mixes by any shapeless crafting recipe: red and yellow dye make orange.", 1.5f, 0.5f, 1.5f, 70)
                .say("Dirt and a water bucket make mud; sand, gravel and water make clay.", 1.5f, 0.5f, 1.5f, 60)
                .say("Results drop into a chest under the basin, or wait for a funnel or a hand.", 1.5f, 0.5f, 1.5f, 70)
                .idle(20);
    }

    private static Scene deployer() {
        return new Scene("Deployer", 3, 3).scale(0.55f).floor()
                .block("ground", Material.GRASS_BLOCK, 1, 0, 1)
                .place("dep", DEPLOYER, 1, 2, 1, DOWN)
                .place("shaft", SHAFT, 1, 3, 1, UP)
                .place("crank", HAND_CRANK, 1, 4, 1, UP)
                .say("A Deployer uses the item it holds, like a right-click.", 1.5f, 3.1f, 1.5f, 50)
                .shows("dep", 2, Material.IRON_HOE)
                .say("Right-click it with an item to load it: here, a hoe.", 1.5f, 3.1f, 1.5f, 50)
                .spin(32, "shaft", "crank")
                .part("dep", 1, 0, -0.7f, 0, 8).part("dep", 2, 0, -0.7f, 0, 8).idle(8)
                .swap("ground", "farmland").sound(Sound.ITEM_HOE_TILL, 1f)
                .part("dep", 1, 0, 0, 0, 8).part("dep", 2, 0, 0, 0, 8).idle(10)
                .say("It reaches the block in front, or the one beyond if that space is empty.", 1.5f, 1.1f, 1.5f, 60)
                .shows("dep", 2, Material.WHEAT_SEEDS)
                .part("dep", 1, 0, -0.7f, 0, 8).part("dep", 2, 0, -0.7f, 0, 8).idle(8)
                .block("crop", "wheat[age=1]", 1, 1, 1)
                .part("dep", 1, 0, 0, 0, 8).part("dep", 2, 0, 0, 0, 8).idle(10)
                .say("It places, plants, bone-meals, tills, strips logs, fills buckets, shears and feeds.", 1.5f, 1.4f, 1.5f, 80)
                .say("Sneak + right-click it with an empty hand: punch mode mines and hits with the item.", 1.5f, 3.1f, 1.5f, 80)
                .idle(20);
    }

    private static Scene drill() {
        return new Scene("Rotary Drill", 5, 3).floor()
                .place("shaft", SHAFT, 0, 0, 1, EAST)
                .place("drill", DRILL, 1, 0, 1, EAST)
                .blocks("stone", "stone", 2, 0, 1, 3, 0, 1)
                .say("A Rotary Drill breaks the block in front of it.", 1.5f, 0.8f, 1.5f, 50)
                .spin(32, "shaft", "drill").idle(25)
                .breaks("stone0").item("c1", Material.COBBLESTONE, 2.5f, 0f, 1.5f).idle(10)
                .say("Drops come out like an iron pickaxe's, and mobs in the way get hurt.", 2.5f, 0.6f, 1.5f, 60)
                .say("Built onto a minecart or a bearing's build, drills dig tunnels.", 1.5f, 0.8f, 1.5f, 60)
                .idle(20);
    }

    // -------------------------------------------------------------- logistics

    private static Scene belt() {
        Color pick = Color.fromRGB(0xF2C94C);
        int start = dev.kinetic.machine.impl.Conveyor.START, mid = dev.kinetic.machine.impl.Conveyor.MIDDLE,
                end = dev.kinetic.machine.impl.Conveyor.END;
        return new Scene("Conveyor Belt", 5, 3).floor()
                .place("s0", SHAFT, 0, 0, 2, SOUTH, 32).place("s3", SHAFT, 3, 0, 2, SOUTH, 32)
                .place("motor", INFINITE_MOTOR, 0, 0, 1, SOUTH, 32)
                .block("chest", "chest[facing=west]", 4, 0, 2)
                .say("To lay a belt, right-click a shaft with Conveyor Belts...", 1.5f, 1.2f, 2.5f, 40)
                .glow(pick, "s0").idle(30)
                .say("...then a second shaft in line with it.", 3.5f, 1.2f, 2.5f, 30)
                .glow(pick, "s3").idle(25)
                .remove("s0", "s3")
                .belt("b0", 0, 0, 2, EAST, start, 0, 32).belt("b1", 1, 0, 2, EAST, mid, 0, 32)
                .belt("b2", 2, 0, 2, EAST, mid, 0, 32).belt("b3", 3, 0, 2, EAST, end, 0, 32)
                .say("The shafts become its pulleys. It takes one belt per block, up to 20.", 1.5f, 1f, 2.5f, 60)
                .item("i1", Material.COPPER_INGOT, 0.4f, 0.45f, 2.5f).move("i1", 3.8f, 0.45f, 2.5f, 45)
                .idle(25).item("i2", Material.IRON_INGOT, 0.4f, 0.45f, 2.5f).move("i2", 3.8f, 0.45f, 2.5f, 45).idle(20)
                .remove("i1").sound(Sound.ENTITY_ITEM_PICKUP, 1f)
                .say("Belts carry items, mobs and players, and deliver into chests and machines.", 3f, 1f, 2.5f, 25)
                .remove("i2").sound(Sound.ENTITY_ITEM_PICKUP, 1.1f)
                .idle(30)
                .place("u0", SHAFT, 0, 0, 0, SOUTH, 32).place("u3", SHAFT, 3, 3, 0, SOUTH, 32)
                .say("Belts can also climb or drop at 45°: as many blocks up as along.", 1.5f, 1.5f, 0.5f, 40)
                .glow(pick, "u0", "u3").idle(30)
                .remove("u0", "u3")
                .belt("u0", 0, 0, 0, EAST, start, 1, 32).belt("u1", 1, 1, 0, EAST, mid, 1, 32)
                .belt("u2", 2, 2, 0, EAST, mid, 1, 32).belt("u3", 3, 3, 0, EAST, end, 1, 32)
                .block("top", "chest[facing=west]", 4, 3, 0)
                .item("i3", Material.GOLD_INGOT, 0.5f, 0.45f, 0.5f).move("i3", 3.6f, 3.55f, 0.5f, 55).idle(55)
                .remove("i3").sound(Sound.ENTITY_ITEM_PICKUP, 1.2f)
                .say("Breaking any part takes the whole belt down and gives the belts back.", 1.5f, 1.5f, 1.5f, 60)
                .say("Sneak to lay belt one block at a time instead.", 1.5f, 1.5f, 1.5f, 50)
                .idle(20);
    }

    private static Scene funnel() {
        return new Scene("Funnel", 5, 3).floor()
                .block("chest", "chest[facing=south]", 1, 0, 1)
                .place("funnel", FUNNEL, 2, 0, 1, EAST)
                .say("Put a Funnel against a chest, depot, basin or machine.", 2.5f, 0.7f, 1.5f, 50)
                .item("a", Material.COBBLESTONE, 2.5f, 0.4f, 1.5f).move("a", 3.4f, 0f, 1.5f, 8).idle(14)
                .item("b", Material.COBBLESTONE, 2.5f, 0.4f, 1.5f).move("b", 3.6f, 0f, 1.7f, 8).idle(6)
                .say("It takes items out and puts them in front of it.", 3.5f, 0.4f, 1.5f, 50)
                .model("funnel", 0, "funnel_push")
                .say("Right-click it with an empty hand to flip it.", 2.5f, 0.7f, 1.5f, 40)
                .move("a", 2.5f, 0.4f, 1.5f, 8).move("b", 2.5f, 0.4f, 1.5f, 8).idle(9)
                .remove("a", "b").sound(Sound.ENTITY_ITEM_PICKUP, 1f)
                .say("Now it pulls items lying in front into what's behind. Redstone pauses it.", 2.5f, 0.7f, 1.5f, 70)
                .idle(20);
    }

    private static final Color INPUT = Color.fromRGB(0x58A6FF);
    private static final Color OUTPUT = Color.fromRGB(0xFFA23A);

    private static Scene arm() {
        return new Scene("Mechanical Arm", 5, 3).floor()
                .block("s1", Material.POLISHED_ANDESITE, 0, 0, 1).block("s2", Material.POLISHED_ANDESITE, 4, 0, 1)
                .place("depot", DEPOT, 0, 1, 1, UP).shows("depot", 1, Material.IRON_INGOT)
                .block("chest", "chest[facing=south]", 4, 1, 1)
                .place("shaft", SHAFT, 2, 0, 1, UP, 24)
                .place("arm", MECHANICAL_ARM, 2, 1, 1, UP).idle(6)
                .say("A Mechanical Arm carries items from block to block. Power it from below.", 2.5f, 2.3f, 1.5f, 70)
                .glow(INPUT, "depot")
                .say("Holding the arm, right-click a block once to make it an input (blue).", 0.5f, 2.1f, 1.5f, 60)
                .glow(OUTPUT, "chest")
                .say("Right-click again for an output (orange). Then sneak and place the arm.", 4.5f, 2.1f, 1.5f, 60)
                .glow((Color) null, "depot", "chest").unsay()
                .arm("arm", 0.5f, 1.85f, 1.5f, 16).idle(24)
                .shows("depot", 1, (Material) null).shows("arm", 5, Material.IRON_INGOT).sound(Sound.ENTITY_ITEM_PICKUP, 1.2f).idle(6)
                .arm("arm", 4.5f, 2f, 1.5f, 20).idle(28)
                .shows("arm", 5, (Material) null).sound(Sound.BLOCK_CHEST_CLOSE, 1.4f)
                .shows("depot", 1, Material.GOLD_INGOT)
                .say("It takes from its inputs in turn and only picks up what an output has room for.", 2.5f, 2.3f, 1.5f, 10)
                .arm("arm", 0.5f, 1.85f, 1.5f, 16).idle(24)
                .shows("depot", 1, (Material) null).shows("arm", 5, Material.GOLD_INGOT).sound(Sound.ENTITY_ITEM_PICKUP, 1.2f).idle(6)
                .arm("arm", 4.5f, 2f, 1.5f, 20).idle(28)
                .shows("arm", 5, (Material) null).sound(Sound.BLOCK_CHEST_CLOSE, 1.4f).idle(20)
                .say("Reach: 5 blocks, up to 16 targets. Faster rotation means faster swings.", 2.5f, 2.3f, 1.5f, 60)
                .glow(INPUT, "depot").glow(OUTPUT, "chest")
                .say("Right-click it with a wrench to change its targets, or with an empty hand to see them.", 2.5f, 2.3f, 1.5f, 70)
                .glow((Color) null, "depot", "chest").idle(20);
    }

    private static Scene vault() {
        return new Scene("Item Vault", 5, 3).floor()
                .place("v1", ITEM_VAULT, 1, 0, 1, UP)
                .say("An Item Vault holds 27 stacks.", 1.5f, 1.3f, 1.5f, 50)
                .place("v2", ITEM_VAULT, 2, 0, 1, UP).model("v1", 0, "item_vault_32").model("v2", 0, "item_vault_16").idle(10)
                .place("v3", ITEM_VAULT, 3, 0, 1, UP).model("v2", 0, "item_vault_48").model("v3", 0, "item_vault_16").idle(10)
                .say("Vaults side by side join into one store, up to 64 blocks.", 2.5f, 1.3f, 1.5f, 60)
                .place("funnel", FUNNEL, 4, 0, 1, EAST)
                .item("a", Material.COPPER_INGOT, 4.5f, 0.4f, 1.5f).move("a", 5.3f, 0f, 1.5f, 8).idle(14)
                .say("Funnels, belts, arms and hoppers put items in and take them out.", 4.5f, 0.8f, 1.5f, 60)
                .glow(true, "v1", "v2", "v3")
                .say("Right-click to look inside. The arrows in the menu turn the pages.", 2.5f, 1.3f, 1.5f, 60)
                .glow(false, "v1", "v2", "v3").idle(20);
    }

    // ----------------------------------------------------------- contraptions

    private static Scene cart() {
        return new Scene("Cart Assembler", 6, 3).scale(0.5f).floor()
                .blocks("ground", "smooth_stone", 0, 0, 1, 1, 0, 1)
                .blocks("ground2", "smooth_stone", 3, 0, 1, 5, 0, 1)
                .place("asm", CART_ASSEMBLER, 2, 0, 1, UP)
                .blocks("rail", "rail[shape=east_west]", 0, 1, 1, 5, 1, 1)
                .say("Put a Cart Assembler under a rail.", 2.5f, 1.2f, 1.5f, 50)
                .block("p1", Material.SPRUCE_PLANKS, 2, 2, 1).block("p2", Material.SPRUCE_PLANKS, 2, 3, 1)
                .block("p3", Material.LANTERN, 2, 4, 1)
                .say("Build on the rail above it.", 2.5f, 4.6f, 1.5f, 40)
                .block("power", Material.REDSTONE_BLOCK, 2, 0, 0).model("asm", 0, "cart_assembler_on")
                .say("Power it with redstone.", 2.5f, 1f, 0.5f, 40)
                .cube("cart", "polished_deepslate", v(-0.9f, 1.05f, 1.12f), v(0.8f, 0.85f, 0.76f))
                .group("load", v(0, 0, 0), v(0, 1, 0), "cart")
                .slide("load", 3, 0, 0, 30).idle(32)
                .join("load", "p1", "p2", "p3")
                .say("The next minecart over it picks the whole build up.", 2.5f, 4.6f, 1.5f, 40)
                .slide("load", 3, 0, 0, 40).idle(40)
                .say("Drills, saws, harvesters, bearings and chests ride along and keep working.", 4.5f, 3f, 1.5f, 70)
                .say("An unpowered assembler further on stops the cart and puts the build back down.", 2.5f, 1.2f, 1.5f, 70)
                .idle(20);
    }

    private static Scene piston() {
        return new Scene("Mechanical Piston", 7, 3).floor()
                .place("pole0", PISTON_POLE, 0, 0, 1, EAST).place("pole1", PISTON_POLE, 1, 0, 1, EAST)
                .place("piston", MECHANICAL_PISTON, 2, 0, 1, EAST)
                .place("crank", HAND_CRANK, 2, 0, 0, NORTH)
                .say("A Mechanical Piston pushes what's on its front out and pulls it back.", 2.5f, 1f, 1.5f, 60)
                .glow(true, "pole0", "pole1")
                .say("Extension Poles lined up behind it give it reach: a block each.", 1f, 0.8f, 1.5f, 60)
                .glow(false, "pole0", "pole1")
                .block("a", Material.SLIME_BLOCK, 3, 0, 1).block("b", Material.OAK_PLANKS, 3, 1, 1)
                .block("c", Material.OAK_PLANKS, 4, 0, 1)
                .group("push", v(0, 0, 0), v(0, 1, 0), "a", "b", "c")
                .spin(32, "crank", "piston").slide("push", 2, 0, 0, 32).extend("piston", 2, 32).idle(34)
                .spin(0, "crank", "piston")
                .say("It moves the block on its front and what's stuck to it.", 5f, 2f, 1.5f, 50)
                .say("Slime and honey stick to the blocks around them; Super Glue sticks anything.", 5f, 2f, 1.5f, 70)
                .spin(-32, "crank", "piston").slide("push", -2, 0, 0, 32).extend("piston", 0, 32).idle(34)
                .spin(0, "crank", "piston")
                .say("Turn it the other way to pull it all back. Players on top ride along.", 3.5f, 2f, 1.5f, 60)
                .idle(20);
    }

    private static Scene chassis() {
        return new Scene("Chassis", 7, 3).floor()
                .place("pole0", PISTON_POLE, 0, 1, 1, EAST).place("pole1", PISTON_POLE, 1, 1, 1, EAST)
                .place("piston", MECHANICAL_PISTON, 2, 1, 1, EAST)
                .place("crank", HAND_CRANK, 2, 1, 0, NORTH)
                .place("frame", CHASSIS, 3, 1, 1, UP)
                .say("A Chassis is a frame for things that move. Its green sides are sticky.", 3.5f, 2f, 1.5f, 60)
                .block("a", Material.OAK_PLANKS, 3, 2, 1)
                .block("b", Material.OAK_PLANKS, 3, 1, 0).block("c", Material.OAK_PLANKS, 4, 1, 1)
                .say("Blocks touching a sticky side move with it: no glue needed.", 3.5f, 3f, 1.5f, 60)
                .group("door", v(0, 0, 0), v(0, 1, 0), "frame", "a", "b", "c")
                .spin(32, "crank", "piston").slide("door", 2, 0, 0, 32).extend("piston", 2, 32).idle(34)
                .spin(0, "crank", "piston")
                .say("Click a side with an empty hand to switch it. Sneak to switch the side opposite.", 5.5f, 3f, 1.5f, 70)
                .say("The wrench sets its reach: up to 8 blocks in a row on every sticky side.", 5.5f, 3f, 1.5f, 70)
                .spin(-32, "crank", "piston").slide("door", -2, 0, 0, 32).extend("piston", 0, 32).idle(34)
                .spin(0, "crank", "piston")
                .say("Switch off sides against a wall or floor that should stay. The bottom starts off.", 3.5f, 3f, 1.5f, 70)
                .idle(20);
    }

    private static Scene pulley() {
        return new Scene("Rope Pulley", 5, 3).scale(0.75f).floor()
                .place("pulley", ROPE_PULLEY, 2, 4, 1, EAST)
                .place("crank", HAND_CRANK, 1, 4, 1, WEST)
                .block("a", Material.SLIME_BLOCK, 2, 3, 1)
                .block("b", Material.OAK_PLANKS, 1, 3, 1).block("c", Material.OAK_PLANKS, 3, 3, 1)
                .block("d", Material.LANTERN, 3, 4, 1)
                .say("A Rope Pulley lowers what hangs below it on a rope.", 2.5f, 5.2f, 1.5f, 50)
                .group("lift", v(0, 0, 0), v(0, 1, 0), "a", "b", "c", "d")
                .spin(32, "crank", "pulley").slide("lift", 0, -3, 0, 48).extend("pulley", 3, 48).idle(50)
                .spin(0, "crank", "pulley")
                .say("Players standing on the build ride along: make a lift.", 2.5f, 1.8f, 1.5f, 60)
                .spin(-32, "crank", "pulley").slide("lift", 0, 3, 0, 48).extend("pulley", 0, 48).idle(50)
                .spin(0, "crank", "pulley")
                .say("Turn it the other way to wind it back up.", 2.5f, 5.2f, 1.5f, 50)
                .say("Slime, honey or Super Glue holds the platform together. It stops at the first thing in the way.", 2.5f, 5.2f, 1.5f, 80)
                .idle(20);
    }

    private static Scene gantry() {
        Scene s = new Scene("Gantry Carriage", 6, 3).floor()
                .place("crank", HAND_CRANK, 0, 3, 1, WEST);
        for (int x = 1; x <= 5; x++) s.place("g" + x, GANTRY_SHAFT, x, 3, 1, EAST);
        return s.say("Gantry Shafts make a track.", 3f, 4f, 1.5f, 40)
                .place("carriage", GANTRY_CARRIAGE, 1, 2, 1, DOWN)
                .block("a", Material.SLIME_BLOCK, 1, 1, 1)
                .place("drill", DRILL, 2, 1, 1, EAST)
                .block("rock", Material.STONE, 4, 1, 1)
                .say("Put a Gantry Carriage on one and build on its front.", 1.5f, 0.6f, 1.5f, 50)
                .group("rig", v(0, 0, 0), v(0, 1, 0), "carriage", "a", "drill")
                .spin(32, "crank", "g1", "g2", "g3", "g4", "g5", "drill")
                .say("While the shaft turns, the carriage carries the build along.", 3f, 4f, 1.5f, 10)
                .slide("rig", 1, 0, 0, 16).idle(30)
                .breaks("rock").item("c1", Material.COBBLESTONE, 4.5f, 0f, 1.5f)
                .slide("rig", 2, 0, 0, 32).idle(34)
                .spin(0, "crank", "g1", "g2", "g3", "g4", "g5", "drill")
                .say("Drills and saws on it work as it goes. It stops at the end of the track.", 3f, 4f, 1.5f, 70)
                .say("Turn the shaft the other way to bring it back.", 3f, 4f, 1.5f, 50)
                .idle(20);
    }

    private static Scene harvester() {
        Scene s = new Scene("Mechanical Harvester", 6, 3).scale(0.55f).floor()
                .blocks("rail", "rail[shape=east_west]", 0, 0, 1, 5, 0, 1)
                .blocks("wheat", "wheat[age=7]", 1, 0, 2, 5, 0, 2)
                .cube("cart", "polished_deepslate", v(0.1f, 0.05f, 1.12f), v(0.8f, 0.85f, 0.76f))
                .block("chest", "chest[facing=south]", 0, 1, 1)
                .place("h", HARVESTER, 0, 1, 2, DOWN)
                .say("A Mechanical Harvester works when it moves, on a cart or a bearing's build.", 0.5f, 1.8f, 2.5f, 70)
                .say("Hang it off the side of a cart, facing down over the crops.", 0.5f, 1.8f, 2.5f, 50)
                .group("cart", v(0, 0, 0), v(0, 1, 0), "cart", "chest", "h");
        for (int x = 1; x <= 5; x++) {
            s.slide("cart", 1, 0, 0, 10).idle(9)
                    .swap("wheat" + (x - 1), "wheat[age=0]")
                    .sound(Sound.BLOCK_CROP_BREAK, 1f);
        }
        return s.say("It picks ripe crops and replants them. The harvest goes into the cart's chest.", 3.5f, 0.6f, 2.5f, 70)
                .say("It also cuts sugar cane, cactus, bamboo, melons and pumpkins.", 3.5f, 0.6f, 2.5f, 60)
                .idle(20);
    }
}
