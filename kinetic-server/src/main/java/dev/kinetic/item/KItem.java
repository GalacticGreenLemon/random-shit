package dev.kinetic.item;

import dev.kinetic.util.Text;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemLore;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every custom item. They are all a vanilla base item with an {@code item_model}
 * pointing into the resource pack, a name, lore, and a tag that identifies them.
 */
public enum KItem {
    SHAFT("Shaft", Text.STEEL, "Carries rotation in a straight line."),
    COGWHEEL("Cogwheel", Text.STEEL, "Meshes with cogwheels beside it,", "reversing the rotation."),
    LARGE_COGWHEEL("Large Cogwheel", Text.STEEL, "Meshes diagonally with small cogwheels:", "small ones spin twice as fast."),
    GEARBOX("Gearbox", Text.STEEL, "Passes rotation out of all six sides.", "Straight-through output is reversed."),
    CLUTCH("Clutch", Text.STEEL, "A shaft that disconnects", "while it gets a redstone signal."),
    GEARSHIFT("Gearshift", Text.STEEL, "A shaft whose far side turns backwards", "while it gets a redstone signal."),
    SPEEDOMETER("Speedometer", Text.STEEL, "A shaft with a dial showing its speed."),
    STRESSOMETER("Stressometer", Text.STEEL, "A shaft with a dial showing how much", "of the network's stress capacity is used."),
    HAND_CRANK("Hand Crank", Text.BRASS, "Right-click to turn. Sneak to turn backwards.", "Source: 32 RPM, 256 SU."),
    WATER_WHEEL("Water Wheel", Text.BRASS, "Place in flowing or falling water.", "Placed on the ground it lies flat:", "run a current past one side.", "Source: up to 16 RPM, 16 SU/RPM."),
    LARGE_WATER_WHEEL("Large Water Wheel", Text.BRASS, "A wheel three blocks across, turned by water", "moving through the space around its middle.", "Needs a clear 3x3 space (air or water).", "Placed on the ground it lies flat.", "Source: up to 8 RPM, 64 SU/RPM."),
    WINDMILL("Windmill Bearing", Text.BRASS, "Build Sails (or wool) on its front face,", "then right-click it with an empty hand.", "More sails: more speed and stress capacity.", "Faster high up and in storms. Source."),
    MECHANICAL_BEARING("Mechanical Bearing", Text.BRASS, "Turns the blocks built on its front face.", "Right-click with an empty hand to start or stop.", "Uses 2 SU/RPM, plus 1 per 16 blocks."),
    SAIL("Sail", Text.BRASS, "Build windmill blades out of these.", "Right-click a placed sail with dye to colour it."),
    INFINITE_MOTOR("Infinite Motor", NamedTextColor.LIGHT_PURPLE, "Admin power source. Right-click to speed up,", "sneak + right-click to slow down."),
    CRUSHING_WHEEL("Crushing Wheel", Text.BRASS, "Place two, two blocks apart, and power one:", "they turn each other. Items dropped between", "them are crushed (more from ores than a mill)", "and fall out underneath. Uses 6 SU/RPM each."),
    MILL("Grinding Mill", Text.BRASS, "Drop or convey items onto it to grind them.", "Power from below or meshing cogwheels.", "Uses 4 SU/RPM."),
    PRESS("Power Press", Text.BRASS, "Presses items lying one block below it.", "Ingots into sheets, nuggets into ingots.", "Uses 8 SU/RPM."),
    DRILL("Rotary Drill", Text.BRASS, "Breaks the block in front of it.", "Uses 4 SU/RPM."),
    SAW("Mechanical Saw", Text.BRASS, "Facing sideways: fells trees, cuts bamboo,", "sugar cane and cactus in front of it.", "Facing up: saws logs dropped on it into", "planks (6 per log). Uses 4 SU/RPM."),
    FAN("Industrial Fan", Text.BRASS, "Blows (or sucks) along its facing.", "Through lava or fire: smelts items.", "Through water: washes items.", "Uses 2 SU/RPM."),
    CONVEYOR("Conveyor Belt", Text.BRASS, "Right-click a shaft, then another in line,", "to connect a belt (level or 45°).", "Sneak to lay it one block at a time.", "Moves anything on top of it and delivers", "into chests and machines. Uses 1 SU/RPM per block."),
    DEPOT("Depot", Text.BRASS, "Holds a stack of items.", "A Power Press directly above works on it.", "Right-click to put items on or take them off."),
    BASIN("Basin", Text.BRASS, "Holds items for a Mechanical Mixer above it.", "Drop, convey or right-click items in.", "Finished items go into a chest below,", "or take them out with a funnel or by hand."),
    MIXER("Mechanical Mixer", Text.BRASS, "Put it on top of a Basin. Mixes what's in", "the basin by any shapeless crafting recipe:", "dyes, concrete powder, books and more.", "Power from above or meshing cogwheels.", "Uses 4 SU/RPM."),
    DEPLOYER("Deployer", Text.BRASS, "Right-click it with an item to give it one.", "Uses the item on the block in front, like a", "right-click: places, plants, bone-meals, tills,", "strips logs, fills buckets, shears and feeds.", "Sneak + right-click (empty hand): punch mode,", "mining and hitting with the item. Uses 4 SU/RPM."),
    HARVESTER("Mechanical Harvester", Text.BRASS, "Picks ripe crops it moves past and replants", "them; cuts sugar cane, cactus and bamboo,", "melons and pumpkins. Works on a minecart", "contraption or a bearing's build.", "Drops go into chests riding along."),
    FUNNEL("Funnel", Text.BRASS, "Place it on a chest, depot or machine.", "Takes items out and puts them in front;", "right-click to make it put items in instead.", "Redstone pauses it. Needs no power."),
    MECHANICAL_ARM("Mechanical Arm", Text.BRASS, "Moves items from its inputs to its outputs.", "Before placing it, right-click chests, depots,", "belts and machines: once for an input (blue),", "twice for an output (orange). Reach: 5 blocks.", "Sneak to place it against one. Power from below.", "Uses 2 SU/RPM."),
    ITEM_VAULT("Item Vault", Text.STEEL, "27 stacks of storage per block. Vaults placed", "together join into one, up to 64 blocks.", "Funnels, belts, arms and hoppers use it;", "right-click to look inside."),
    CART_ASSEMBLER("Cart Assembler", Text.BRASS, "Put it under a rail. Powered by redstone,", "a minecart rolling over picks up the build", "standing on the rail above. Unpowered,", "a loaded minecart stops and unloads here."),
    MECHANICAL_PISTON("Mechanical Piston", Text.BRASS, "Pushes the blocks built on its front out", "and pulls them back. Line Extension Poles", "up behind it: a block of reach each.", "Turn it one way to extend, the other to", "retract. Power it from any side.", "Uses 2 SU/RPM moving, plus 1 per 16 blocks."),
    PISTON_POLE("Piston Extension Pole", Text.STEEL, "Line these up behind a Mechanical Piston:", "each gives it one more block of reach."),
    ROPE_PULLEY("Rope Pulley", Text.BRASS, "Lowers the blocks hanging below it on a rope", "and winds them back up: lifts and elevators.", "Turn it one way to lower, the other to raise.", "Players standing on the build ride along.", "Uses 2 SU/RPM moving, plus 1 per 16 blocks."),
    GANTRY_SHAFT("Gantry Shaft", Text.STEEL, "A shaft with a rack: a track for", "Gantry Carriages. While it turns, the", "carriages on it move along the line."),
    GANTRY_CARRIAGE("Gantry Carriage", Text.BRASS, "Place it on the side of a Gantry Shaft", "and build on its front. While the shaft", "turns, it carries the build along until", "the shaft ends. Drills and saws on it work."),
    CHASSIS("Chassis", Text.STEEL, "A frame for doors, lifts and moving rooms.", "Pistons, pulleys and gantries take along", "what touches its sticky (green) sides.", "Empty hand: switch the side you click", "(sneak: the side opposite).", "Wrench: reach further, up to 8 blocks."),
    SUPER_GLUE("Super Glue", Text.BRASS, "Right-click two corners to glue the blocks", "between them together. Pistons, pulleys and", "gantries move glued blocks as one.", "Sneak + right-click a glued block to unglue.", "Hold it to see the glue nearby."),
    WRENCH("Wrench", NamedTextColor.WHITE, "Right-click a machine to rotate it.", "Sneak + right-click to pick it up.", "Hold it to read speed and stress."),
    MACHINE_CASING("Machine Casing", NamedTextColor.WHITE, "A sturdy frame for building machines."),
    IRON_SHEET("Iron Sheet", NamedTextColor.WHITE, "Made in a Power Press."),
    COPPER_SHEET("Copper Sheet", NamedTextColor.WHITE, "Made in a Power Press."),
    GOLD_SHEET("Gold Sheet", NamedTextColor.WHITE, "Made in a Power Press.");

    public static final String NAMESPACE = "kinetic";
    public static final NamespacedKey ID_KEY = new NamespacedKey(NAMESPACE, "item");
    /** The vanilla item every custom item is built on. Clocks aren't used in any vanilla recipe. */
    public static final Material BASE = Material.CLOCK;

    private static final Map<String, KItem> BY_ID = new HashMap<>();

    static {
        for (KItem item : values()) BY_ID.put(item.id, item);
    }

    private final String id;
    private final String displayName;
    private final TextColor color;
    private final String[] lore;

    KItem(String displayName, TextColor color, String... lore) {
        this.id = name().toLowerCase(Locale.ROOT);
        this.displayName = displayName;
        this.color = color;
        this.lore = lore;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public ItemStack stack() {
        return stack(1);
    }

    public ItemStack stack(int amount) {
        ItemStack stack = ItemStack.of(BASE, amount);
        stack.setData(DataComponentTypes.ITEM_MODEL, Key.key(NAMESPACE, id));
        stack.setData(DataComponentTypes.ITEM_NAME, Component.text(displayName, color));
        List<Component> lines = new ArrayList<>();
        for (String line : lore) lines.add(Text.info(line));
        stack.setData(DataComponentTypes.LORE, ItemLore.lore(lines));
        if (this == WRENCH || this == SUPER_GLUE) stack.setData(DataComponentTypes.MAX_STACK_SIZE, 1);
        stack.editPersistentDataContainer(pdc -> pdc.set(ID_KEY, PersistentDataType.STRING, id));
        return stack;
    }

    public boolean matches(ItemStack stack) {
        return of(stack) == this;
    }

    public static KItem of(ItemStack stack) {
        if (stack == null || stack.getType() != BASE) return null;
        String id = stack.getPersistentDataContainer().get(ID_KEY, PersistentDataType.STRING);
        return id == null ? null : BY_ID.get(id);
    }

    public static KItem byId(String id) {
        return BY_ID.get(id.toLowerCase(Locale.ROOT));
    }

    /** An item that only exists to be shown by a display entity (a machine part). */
    public static ItemStack modelStack(String model) {
        ItemStack stack = ItemStack.of(BASE);
        stack.setData(DataComponentTypes.ITEM_MODEL, Key.key(NAMESPACE, model));
        return stack;
    }

    /** Like {@link #modelStack(String)}, tinted (models with a dye tint use it). */
    public static ItemStack modelStack(String model, org.bukkit.Color tint) {
        ItemStack stack = modelStack(model);
        if (tint != null) {
            stack.setData(DataComponentTypes.DYED_COLOR, io.papermc.paper.datacomponent.item.DyedItemColor.dyedItemColor(tint));
        }
        return stack;
    }
}
