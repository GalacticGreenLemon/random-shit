package dev.kinetic.item;

import dev.kinetic.util.Text;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemLore;
import io.papermc.paper.datacomponent.item.WrittenBookContent;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The Kinetic Guide: a vanilla written book explaining every machine, with
 * clickable contents. Right-clicking a machine with it opens that machine's
 * entry (see {@code GuideListener}).
 */
public final class Guide {
    public static final NamespacedKey KEY = new NamespacedKey(KItem.NAMESPACE, "guide");
    public static final String TITLE = "Kinetic Guide";

    private static final TextColor HEAD = TextColor.color(0x7A4A00);
    private static final TextColor NOTE = TextColor.color(0x4A4A4A);
    private static final TextColor LINK = TextColor.color(0x1D4F91);
    /** A book page is 114 pixels wide and 14 lines tall; keep a little slack for rounding. */
    private static final int WIDTH = 111;
    private static final int LINES = 14;

    private record Entry(String title, KItem item, String recipe, String... paragraphs) {
    }

    private record Chapter(String title, String intro, List<Entry> entries) {
    }

    /** A piece of text in one style. */
    private record Run(String text, TextColor color, boolean bold, ClickEvent click) {
        Run(String text, TextColor color, boolean bold) {
            this(text, color, bold, null);
        }
    }

    private static List<Component> pages;
    private static Integer version;
    private static final Map<KItem, List<Component>> ALONE = new EnumMap<>(KItem.class);
    private static final Map<KItem, Integer> FIRST_PAGE = new EnumMap<>(KItem.class);

    private Guide() {
    }

    // ------------------------------------------------------------------ content

    private static List<Chapter> chapters() {
        return List.of(
                new Chapter("Getting started", "How rotation gets from a source to a machine.", List.of(
                        new Entry("Rotation", null, null,
                                "Machines here run on rotation. A source (a hand crank, water wheel or windmill) turns; shafts and cogwheels carry the turning; machines use it.",
                                "Speed is in RPM. Every machine puts stress (SU) on its network, and the sources carry only so much. Ask too much and the whole network stops and smokes."),
                        new Entry("Reading a network", null, null,
                                "Hold a Wrench and look at a machine: the bar above your hotbar shows its speed and the network's stress. A Speedometer or Stressometer shows it on a dial.",
                                "Two sources turning against each other, gears locked in a loop, or anything over 256 RPM jams a network. Break a part to free it."),
                        new Entry("Placing parts", null, null,
                                "Click the side of a shaft line to put the next shaft, cogwheel, clutch or gauge on its end. A cogwheel placed against a large one drops into the spot where they mesh. Click the top or end of a belt to extend it.",
                                "Sneak while placing to place plainly. A Wrench turns a machine (right-click) or picks it up (sneak + right-click)."))),
                new Chapter("Power", "Sources: where rotation comes from.", List.of(
                        new Entry("Hand Crank", KItem.HAND_CRANK, "3 planks on top, a shaft below the right one",
                                "Right-click to turn it for a few seconds; sneak to turn it backwards. Put it on the end of a shaft.",
                                "32 RPM, 256 SU."),
                        new Entry("Water Wheel", KItem.WATER_WHEEL, "a shaft surrounded by 8 planks",
                                "Place it in flowing or falling water, against a wall or on the end of a shaft. Placed on the ground it lies flat: run a current past one side of it.",
                                "Up to 16 RPM, 16 SU per RPM."),
                        new Entry("Large Water Wheel", KItem.LARGE_WATER_WHEEL, "a water wheel in the middle, logs on the sides, planks in the corners",
                                "Three blocks across, it needs a clear 3x3 space. Water moving past one side turns it; water on both sides cancels out. On the ground it lies flat.",
                                "Up to 8 RPM, 64 SU per RPM."),
                        new Entry("Windmill Bearing", KItem.WINDMILL, "wooden slab / machine casing / shaft, stacked",
                                "Place it on a wall, take a shaft off its back, and build blades of Sails (or wool) on its front. Right-click it with an empty hand to start; again to stop.",
                                "More sails turn it faster and carry more stress, up to 24 RPM; faster up high and in storms. Sneak + right-click reverses it."),
                        new Entry("Sail", KItem.SAIL, "stick, wool, stick in a row (makes 2)",
                                "Blades for windmills. A sail placed against a sail grows the blade. Right-click one with dye to colour it."))),
                new Chapter("Transmission", "Carrying rotation, and changing its speed.", List.of(
                        new Entry("Shaft", KItem.SHAFT, "2 iron ingots, stacked (makes 8)",
                                "Carries rotation in a straight line at the same speed."),
                        new Entry("Cogwheel", KItem.COGWHEEL, "a shaft with 4 planks around it (makes 2)",
                                "A shaft with teeth. Cogwheels side by side on parallel axles mesh and turn opposite ways."),
                        new Entry("Large Cogwheel", KItem.LARGE_COGWHEEL, "a cogwheel with 4 planks around it",
                                "Meshes with a small cogwheel on the diagonal. The small one turns twice as fast (and puts twice the stress on what's behind it): that's how you change speed."),
                        new Entry("Gearbox", KItem.GEARBOX, "machine casing + cogwheel",
                                "Passes rotation out of all six sides, so lines can turn corners. Straight through, it turns backwards."),
                        new Entry("Clutch", KItem.CLUTCH, "machine casing + shaft + redstone",
                                "A shaft that lets go while it gets a redstone signal."),
                        new Entry("Gearshift", KItem.GEARSHIFT, "machine casing + cogwheel + redstone",
                                "A shaft that turns everything past it backwards while it gets a redstone signal."),
                        new Entry("Speedometer", KItem.SPEEDOMETER, "machine casing + shaft + compass",
                                "A shaft with a dial showing how fast it turns."),
                        new Entry("Stressometer", KItem.STRESSOMETER, "speedometer + iron sheet",
                                "A shaft with a dial showing how much of the network's stress capacity is in use."))),
                new Chapter("Processing", "Turning items into other items.", List.of(
                        new Entry("Grinding Mill", KItem.MILL, "grindstone + machine casing + cogwheel",
                                "Drop items on it or bring them on a belt. Cobblestone to gravel, gravel to sand, ores to extra raw ore, flowers to dye, and more.",
                                "Power it from below or from a meshing cogwheel. 4 SU per RPM."),
                        new Entry("Crushing Wheel", KItem.CRUSHING_WHEEL, "a shaft in the middle, cobblestone on the sides, iron sheets in the corners (makes 2)",
                                "Place two with a one-block gap and power one; they turn each other. Items dropped in the gap are crushed (more from ores than the mill) and fall out underneath, into a chest, depot or belt.",
                                "Mobs in the gap get hurt. 6 SU per RPM each."),
                        new Entry("Power Press", KItem.PRESS, "shaft / machine casing / iron block, stacked",
                                "Presses items one block below it, on the ground, a depot or a belt: ingots into sheets, 9 nuggets into an ingot.",
                                "Sheets only come from the press, so build one early. 8 SU per RPM."),
                        new Entry("Mechanical Saw", KItem.SAW, "iron sheets on top and both sides, a shaft in the middle, casing below",
                                "Facing sideways it fells the whole tree in front of it (only natural trees, not your house) and cuts bamboo, sugar cane, cactus, melons and pumpkins.",
                                "Facing up, it saws logs dropped on it into 6 planks each. 4 SU per RPM."),
                        new Entry("Industrial Fan", KItem.FAN, "copper sheets on top and both sides, a shaft in the middle, casing below",
                                "Blows along its facing (or pulls, turned the other way), moving items, mobs and players.",
                                "Blowing through lava, fire or a lit campfire it smelts items in the air; through water it washes them. 2 SU per RPM."),
                        new Entry("Basin", KItem.BASIN, "andesite in a U, an iron sheet in the bottom middle",
                                "Needs no power. Items dropped, conveyed or right-clicked in land on its floor. Finished items go into a chest or depot under it, or wait for a funnel or an empty hand."),
                        new Entry("Mechanical Mixer", KItem.MIXER, "cogwheel / machine casing / iron sheet, stacked",
                                "Put it on a basin. It mixes what the basin holds by any shapeless crafting recipe: dyes, concrete powder, books and more.",
                                "4 dirt + a water bucket makes mud; 2 sand + 2 gravel + a water bucket makes clay. 4 SU per RPM."),
                        new Entry("Deployer", KItem.DEPLOYER, "shaft / machine casing / copper sheet, stacked",
                                "Right-click it with an item to load it. It uses the item on the block in front like a right-click: places, plants, bone-meals, tills, strips logs, fills buckets, shears and feeds.",
                                "Sneak + right-click (empty hand) switches to punch mode: it mines and hits with the item. 4 SU per RPM."),
                        new Entry("Rotary Drill", KItem.DRILL, "iron sheets on top and both sides, an iron ingot in the middle, casing below",
                                "Breaks the block in front of it, with iron-pickaxe drops, and hurts mobs in the way. 4 SU per RPM."))),
                new Chapter("Logistics", "Moving items between machines.", List.of(
                        new Entry("Conveyor Belt", KItem.CONVEYOR, "3 dried kelp on top, shaft / casing / shaft below (makes 4)",
                                "Holding belts, right-click a level shaft, then a second shaft in line with it: level, or 45° up or down. The shafts become pulleys and the belt fills in between, one belt per block, up to 20. Breaking any part takes it all down and gives the belts back.",
                                "Carries items, mobs and players, and delivers into chests, hoppers, furnaces, mills and depots at its end. Sneak to lay belt one block at a time; belts in a line drive each other. 1 SU per RPM per block."),
                        new Entry("Depot", KItem.DEPOT, "machine casing + smooth stone slab",
                                "Holds one stack. Right-click to put items on or take them off. A press above works on it, and its results wait on the depot."),
                        new Entry("Funnel", KItem.FUNNEL, "an iron sheet above dried kelp (makes 2)",
                                "Needs no power. On a chest, furnace, depot, basin or machine it takes items out and puts them in front. Right-click it with an empty hand to flip it: it then pulls items lying in front into what's behind.",
                                "Redstone pauses it."),
                        new Entry("Mechanical Arm", KItem.MECHANICAL_ARM, "copper sheet between two iron nuggets / shaft / machine casing",
                                "Carries items from its inputs to its outputs: chests, barrels, furnaces, depots, belts, basins, mills, saws, deployers and vaults. Holding the arm, right-click a block once to make it an input (blue), again for an output (orange), and again to clear it. Then sneak and place the arm within 5 blocks.",
                                "Right-click a placed arm with a wrench to change its targets, or with an empty hand to see them. Up to 16. It takes from its inputs in turn and only picks up what an output has room for.",
                                "Power it from below. It swings faster the faster it turns. 2 SU per RPM."),
                        new Entry("Item Vault", KItem.ITEM_VAULT, "iron sheet / barrel / iron sheet, stacked",
                                "Holds 27 stacks. Vaults side by side join into one store of up to 64 blocks, and their frames merge.",
                                "Funnels, belts, arms and hoppers put items in and take them out. Right-click to look inside; the arrows turn the pages."))),
                new Chapter("Contraptions", "Moving builds: bearings, carts, pistons, pulleys and gantries.", List.of(
                        new Entry("Mechanical Bearing", KItem.MECHANICAL_BEARING, "iron sheet / machine casing / shaft, stacked",
                                "Driven by a shaft from behind, it turns what's built on its front (up to 256 blocks). Right-click with an empty hand to start or stop; the blocks are put back on the nearest quarter turn.",
                                "Chests and barrels come along with what's in them. 2 SU per RPM, plus 1 per 16 blocks."),
                        new Entry("Tunnel bores", null, null,
                                "Drills, saws and harvesters built onto a bearing's build work as it turns. Drills on a bearing facing a wall dig out the whole face; saws fell the trees they swing into.",
                                "Put a chest on the build to catch what they dig. They only break what the player who started the bearing could."),
                        new Entry("Cart Assembler", KItem.CART_ASSEMBLER, "rail / machine casing / redstone, stacked",
                                "Put it under a rail and build on the rail above. Powered, the next minecart over it picks the whole build up. Unpowered, it stops a loaded cart and puts the build back down."),
                        new Entry("Machines on carts", null, null,
                                "Carts carry windmill and mechanical bearings (assemble them first), drills, saws, harvesters, and chests with their contents.",
                                "A mechanical bearing on a cart turns with the wheels. A cart's drills stop it until they're through; a bore turns until the face ahead is clear."),
                        new Entry("Mechanical Harvester", KItem.HARVESTER, "3 iron sheets on top; iron sheet / casing / iron sheet below",
                                "Works when it moves, on a cart or a bearing's build. Picks ripe crops in its space and the one it faces and replants them; cuts sugar cane, cactus, bamboo, melons and pumpkins.",
                                "On a cart, hang it off the side facing down over crops beside the track."),
                        new Entry("What pistons move", null, null,
                                "Bearings and carts take everything connected. Pistons, pulleys and gantries only take the block on their front and what's stuck to it.",
                                "Slime and honey stick to every side but the far front, so a lift won't grab the floor. Torches, lanterns, rails and the like go with the block they're on. A Chassis or Super Glue holds the rest. A piston also shoves what's in line ahead."),
                        new Entry("Chassis", KItem.CHASSIS, "log / machine casing / log, stacked (makes 4)",
                                "A frame for doors, lifts and moving rooms. Pistons, pulleys and gantries take along the blocks on its sticky (green) sides. Chassis next to each other always hold together.",
                                "Click a side with an empty hand to make it sticky or not; sneak to switch the side opposite. The wrench sets how many blocks in a row each side takes, up to 8. New ones copy a chassis beside them.",
                                "Turn off sides touching a wall, floor or door frame that should stay put. The bottom starts off."),
                        new Entry("Mechanical Piston", KItem.MECHANICAL_PISTON, "a piston / machine casing / shaft, stacked",
                                "Pushes what's on its front out and pulls it back: one block of reach per Extension Pole lined up behind it. Turn it one way to extend, the other to retract; power it from any side.",
                                "Players standing on the build ride along. 2 SU per RPM while moving, plus 1 per 16 blocks."),
                        new Entry("Extension Pole", KItem.PISTON_POLE, "iron ingot / planks / iron ingot, stacked (makes 4)",
                                "Line them up behind a Mechanical Piston, along its length: each one is a block more reach, up to 32."),
                        new Entry("Rope Pulley", KItem.ROPE_PULLEY, "machine casing / wool / iron sheet, stacked",
                                "Lowers what hangs below it on a rope and winds it back up, up to 192 blocks: lifts and elevators. Turn it one way to lower, the other to raise; power it at either end of its axle.",
                                "Players on the build ride along. It stops at the first thing in the way."),
                        new Entry("Gantry Shaft", KItem.GANTRY_SHAFT, "iron sheet / shaft / iron sheet, stacked (makes 4)",
                                "A shaft with a rack on it. Lay a line of them as a track; they pass power on like shafts."),
                        new Entry("Gantry Carriage", KItem.GANTRY_CARRIAGE, "wooden slab / machine casing / cogwheel, stacked",
                                "Place it on the side of a gantry shaft and build on its front. While the shaft turns it carries the build along the track, which way depending on the spin, and puts it down at the end or when the shaft stops.",
                                "Drills and saws on it work as it goes."))),
                new Chapter("Tools and parts", "", List.of(
                        new Entry("Wrench", KItem.WRENCH, "nugget, nugget on top; an ingot in the middle; a stick below",
                                "Right-click a machine to turn it; sneak + right-click to pick it up. Hold it and look at a machine to read its speed and stress."),
                        new Entry("Super Glue", KItem.SUPER_GLUE, "2 slime balls and an iron sheet, any shape",
                                "Right-click one corner, then the opposite one: everything in that box is glued together, up to 24 blocks a side. Sneak + right-click a glued block to unglue it.",
                                "Hold it to see the glue nearby. The glue goes with the build when it moves."),
                        new Entry("Machine Casing", KItem.MACHINE_CASING, "iron nuggets in the corners, planks on the sides, andesite in the middle (makes 2)",
                                "The frame most machines are built from."),
                        new Entry("Sheets", KItem.IRON_SHEET, null,
                                "Iron, copper and gold sheets are pressed from ingots in a Power Press. Nothing else makes them.")))
        );
    }

    // ------------------------------------------------------------------ public

    /** The whole guide's pages. */
    public static synchronized List<Component> pages() {
        if (pages == null) build();
        return pages;
    }

    /** The whole guide, to open without holding it. */
    public static Book book() {
        return Book.book(Component.text(TITLE), Component.text("KineticServer"), pages());
    }

    /** Just one item's entry, with a link to the whole guide; null if it has none. */
    public static Book entry(KItem item) {
        pages();
        if (item == KItem.COPPER_SHEET || item == KItem.GOLD_SHEET) item = KItem.IRON_SHEET;
        List<Component> p = ALONE.get(item);
        return p == null ? null : Book.book(Component.text(TITLE), Component.text("KineticServer"), p);
    }

    /** An item's entry as plain paragraphs, the recipe last; empty if it has none. */
    public static List<String> text(KItem item) {
        if (item == KItem.COPPER_SHEET || item == KItem.GOLD_SHEET) item = KItem.IRON_SHEET;
        for (Chapter c : chapters()) {
            for (Entry e : c.entries) {
                if (e.item != item) continue;
                List<String> out = new ArrayList<>(List.of(e.paragraphs));
                if (e.recipe != null) out.add("Recipe: " + e.recipe);
                return out;
            }
        }
        return List.of();
    }

    /** A copy of the guide to hold. */
    public static ItemStack stack() {
        ItemStack stack = ItemStack.of(Material.WRITTEN_BOOK);
        stack.setData(DataComponentTypes.WRITTEN_BOOK_CONTENT, WrittenBookContent.writtenBookContent(TITLE, "KineticServer")
                .addPages(pages()).resolved(true).build());
        stack.setData(DataComponentTypes.LORE, ItemLore.lore(List.of(
                Text.info("Right-click a machine with it to see"),
                Text.info("how it works, or anywhere else to"),
                Text.info("pick a machine. /kinetic guide reads it."))));
        stack.editPersistentDataContainer(pdc -> pdc.set(KEY, PersistentDataType.INTEGER, version()));
        return stack;
    }

    /**
     * A light copy for the recipe book to show (the whole guide is large to
     * send with every recipe list). It fills itself in the first time it's read.
     */
    public static ItemStack light() {
        ItemStack stack = ItemStack.of(Material.WRITTEN_BOOK);
        stack.setData(DataComponentTypes.WRITTEN_BOOK_CONTENT, WrittenBookContent.writtenBookContent(TITLE, "KineticServer")
                .addPage(Component.text("Right-click to read the guide.")).resolved(true).build());
        stack.setData(DataComponentTypes.LORE, ItemLore.lore(List.of(
                Text.info("Right-click a machine with it to see"),
                Text.info("how it works, or anywhere else to"),
                Text.info("pick a machine. /kinetic guide reads it."))));
        stack.editPersistentDataContainer(pdc -> pdc.set(KEY, PersistentDataType.INTEGER, 0));
        return stack;
    }

    /** Brings a held copy up to date, in place. */
    public static void refresh(ItemStack stack) {
        stack.setData(DataComponentTypes.WRITTEN_BOOK_CONTENT, WrittenBookContent.writtenBookContent(TITLE, "KineticServer")
                .addPages(pages()).resolved(true).build());
        stack.editPersistentDataContainer(pdc -> pdc.set(KEY, PersistentDataType.INTEGER, version()));
    }

    public static boolean is(ItemStack stack) {
        return stack != null && stack.getType() == Material.WRITTEN_BOOK
                && stack.getPersistentDataContainer().has(KEY, PersistentDataType.INTEGER);
    }

    /** Whether a held copy is from an older version of the guide. */
    public static boolean outdated(ItemStack stack) {
        Integer v = stack.getPersistentDataContainer().get(KEY, PersistentDataType.INTEGER);
        return v == null || v != version();
    }

    /** Changes whenever the guide's text or layout does (and stays the same across restarts). */
    private static synchronized int version() {
        if (version == null) {
            int h = 1;
            for (Component c : pages()) h = 31 * h + GsonComponentSerializer.gson().serialize(c).hashCode();
            version = h;
        }
        return version;
    }

    // ------------------------------------------------------------------ layout

    private static void build() {
        List<Chapter> chapters = chapters();
        // Work out where everything starts: cover, contents, then each chapter
        // page followed by its entries.
        List<Integer> chapterPage = new ArrayList<>();
        List<List<Integer>> entryPage = new ArrayList<>();
        List<List<List<List<List<Run>>>>> entryBodies = new ArrayList<>();
        int page = 3;
        for (Chapter c : chapters) {
            chapterPage.add(page++);
            List<Integer> starts = new ArrayList<>();
            List<List<List<List<Run>>>> bodies = new ArrayList<>();
            for (Entry e : c.entries) {
                List<List<List<Run>>> body = layout(e);
                starts.add(page);
                page += body.size();
                bodies.add(body);
                if (e.item != null) FIRST_PAGE.put(e.item, starts.getLast());
            }
            entryPage.add(starts);
            entryBodies.add(bodies);
        }

        List<Component> out = new ArrayList<>();
        // Cover.
        List<List<Run>> cover = new ArrayList<>();
        cover.addAll(wrap(List.of(new Run(TITLE, HEAD, true))));
        cover.add(List.of());
        cover.addAll(wrap(List.of(new Run("Machines that run on rotation: sources, shafts, cogwheels, and the machines they drive.", null, false))));
        cover.add(List.of());
        cover.addAll(wrap(List.of(new Run("Right-click a machine with this book to watch how it works. Recipes are in your recipe book too.", NOTE, false))));
        out.add(render(bottom(cover, link("Contents >", 2))));
        // Contents.
        List<List<Run>> contents = new ArrayList<>(wrap(List.of(new Run("Contents", HEAD, true))));
        contents.add(List.of());
        for (int i = 0; i < chapters.size(); i++) contents.add(link(chapters.get(i).title, chapterPage.get(i)));
        out.add(render(contents));
        // Chapters and entries.
        for (int i = 0; i < chapters.size(); i++) {
            Chapter c = chapters.get(i);
            List<List<Run>> lines = new ArrayList<>(wrap(List.of(new Run(c.title, HEAD, true))));
            List<List<Run>> intro = c.intro.isEmpty() ? List.of() : wrap(List.of(new Run(c.intro, NOTE, false)));
            int room = LINES - 1 - lines.size() - c.entries.size();
            if (intro.size() <= room) {
                lines.addAll(intro);
                room -= intro.size();
            }
            if (room > 0) lines.add(List.of());
            for (int j = 0; j < c.entries.size(); j++) lines.add(link(c.entries.get(j).title, entryPage.get(i).get(j)));
            out.add(render(bottom(lines, link("< Contents", 2))));
            for (int j = 0; j < c.entries.size(); j++) {
                Entry e = c.entries.get(j);
                List<List<List<Run>>> body = entryBodies.get(i).get(j);
                out.addAll(paginate(body, link("< " + c.title, chapterPage.get(i))));
                if (e.item != null) {
                    List<Run> back = List.of(new Run("Open the whole guide", LINK, false,
                            ClickEvent.runCommand("/kinetic guide")));
                    ALONE.put(e.item, paginate(body, back));
                }
            }
        }
        pages = List.copyOf(out);
    }

    /**
     * Lays an entry out on pages of 13 lines (the 14th is kept for a link
     * back): its title, then its paragraphs with a blank line between them,
     * starting a new page rather than splitting a paragraph where it can.
     */
    private static List<List<List<Run>>> layout(Entry e) {
        List<List<List<Run>>> paras = new ArrayList<>();
        for (String p : e.paragraphs) paras.add(wrap(List.of(new Run(p, null, false))));
        if (e.recipe != null) {
            paras.add(wrap(List.of(new Run("Recipe:", NOTE, true), new Run(e.recipe, NOTE, false))));
        }
        int per = LINES - 1;
        List<List<List<Run>>> pages = new ArrayList<>();
        List<List<Run>> page = new ArrayList<>(wrap(List.of(new Run(e.title, HEAD, true))));
        for (List<List<Run>> para : paras) {
            int gap = page.isEmpty() ? 0 : 1;
            if (page.size() + gap + para.size() <= per) {
                if (gap == 1) page.add(List.of());
                page.addAll(para);
                continue;
            }
            if (para.size() <= per) {
                pages.add(page);
                page = new ArrayList<>(para);
                continue;
            }
            // Longer than a page: split it.
            if (gap == 1 && page.size() + 1 < per) page.add(List.of());
            for (List<Run> line : para) {
                if (page.size() >= per) {
                    pages.add(page);
                    page = new ArrayList<>();
                }
                page.add(line);
            }
        }
        pages.add(page);
        return pages;
    }

    /** The pages of an entry; the last one ends with {@code back} on its bottom line. */
    private static List<Component> paginate(List<List<List<Run>>> pages, List<Run> back) {
        List<Component> out = new ArrayList<>();
        for (int i = 0; i < pages.size(); i++) {
            out.add(render(i == pages.size() - 1 ? bottom(pages.get(i), back) : pages.get(i)));
        }
        return out;
    }

    /** {@code lines} with {@code footer} on the page's bottom line. */
    private static List<List<Run>> bottom(List<List<Run>> lines, List<Run> footer) {
        List<List<Run>> out = new ArrayList<>(lines);
        while (out.size() < LINES - 1) out.add(List.of());
        out.add(footer);
        return out;
    }

    private static List<Run> link(String text, int page) {
        return List.of(new Run(text, LINK, false, ClickEvent.changePage(page)));
    }

    /** Breaks styled text into lines that fit the page, at spaces. */
    private static List<List<Run>> wrap(List<Run> runs) {
        List<List<Run>> lines = new ArrayList<>();
        List<Run> line = new ArrayList<>();
        int width = 0;
        for (Run r : runs) {
            String[] words = r.text.split(" ");
            for (int i = 0; i < words.length; i++) {
                String w = words[i];
                if (w.isEmpty()) continue;
                int ww = width(w, r.bold);
                int space = width(" ", r.bold);
                if (!line.isEmpty() && width + space + ww > WIDTH) {
                    lines.add(line);
                    line = new ArrayList<>();
                    width = 0;
                }
                String piece = line.isEmpty() ? w : " " + w;
                line.add(new Run(piece, r.color, r.bold, r.click));
                width += (line.size() == 1 ? 0 : space) + ww;
            }
        }
        if (!line.isEmpty()) lines.add(line);
        return lines;
    }

    private static Component render(List<List<Run>> lines) {
        TextComponent.Builder page = Component.text();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) page.append(Component.newline());
            for (Run r : lines.get(i)) {
                Component c = Component.text(r.text, r.color == null ? NamedTextColor.BLACK : r.color);
                if (r.bold) c = c.decorate(TextDecoration.BOLD);
                if (r.click != null) {
                    c = c.clickEvent(r.click).decorate(TextDecoration.UNDERLINED)
                            .hoverEvent(HoverEvent.showText(Component.text(
                                    r.click.action() == ClickEvent.Action.CHANGE_PAGE ? "Go to this page" : "Open the whole guide")));
                }
                page.append(c);
            }
        }
        return page.build();
    }

    /** Width in pixels of text in the default font (bold adds one per character). */
    static int width(String s, boolean bold) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) w += advance(s.charAt(i)) + (bold ? 1 : 0);
        return w;
    }

    private static int advance(char c) {
        return switch (c) {
            case ' ', '"', '(', ')', '*', 'I', '[', ']', 't', '{', '}' -> 4;
            case '!', '\'', ',', '.', ':', ';', '|', 'i' -> 2;
            case '`', 'l' -> 3;
            case '<', '>', 'f', 'k' -> 5;
            case '@', '~' -> 7;
            default -> c < 128 ? 6 : 8;
        };
    }
}
