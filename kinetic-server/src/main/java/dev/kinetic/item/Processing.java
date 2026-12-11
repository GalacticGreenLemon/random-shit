package dev.kinetic.item;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.Tag;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Recipes for the mill, crushing wheels, press, saw and fan. */
public final class Processing {
    public record Output(ItemStack stack, double chance) {
    }

    public record MillRecipe(List<Output> outputs, int ticksAt32Rpm) {
    }

    public record PressRecipe(int inputCount, ItemStack result) {
    }

    public record SawRecipe(ItemStack result) {
    }

    private static final Map<Material, MillRecipe> MILL = new EnumMap<>(Material.class);
    private static final Map<Material, PressRecipe> PRESS = new EnumMap<>(Material.class);
    private static final Map<Material, List<Output>> WASH = new EnumMap<>(Material.class);
    private static final Map<Material, ItemStack> SMELT = new EnumMap<>(Material.class);
    private static final Map<Material, SawRecipe> SAW = new EnumMap<>(Material.class);
    private static final Map<Material, List<Output>> CRUSH = new EnumMap<>(Material.class);

    private Processing() {
    }

    private static Output out(Material m, int amount, double chance) {
        return new Output(new ItemStack(m, amount), chance);
    }

    private static Output out(Material m, int amount) {
        return out(m, amount, 1);
    }

    private static void mill(Material in, int ticks, Output... outputs) {
        MILL.put(in, new MillRecipe(List.of(outputs), ticks));
    }

    private static void crush(Material in, Output... outputs) {
        CRUSH.put(in, List.of(outputs));
    }

    private static Material stoneOf(Material ore) {
        return ore.name().startsWith("DEEPSLATE_") ? Material.COBBLED_DEEPSLATE : Material.COBBLESTONE;
    }

    public static void init() {
        // --- Grinding mill
        mill(Material.COBBLESTONE, 40, out(Material.GRAVEL, 1));
        mill(Material.GRAVEL, 40, out(Material.SAND, 1), out(Material.FLINT, 1, 0.1));
        mill(Material.SANDSTONE, 40, out(Material.SAND, 4));
        mill(Material.RED_SANDSTONE, 40, out(Material.RED_SAND, 4));
        mill(Material.BONE, 30, out(Material.BONE_MEAL, 5));
        mill(Material.SUGAR_CANE, 20, out(Material.SUGAR, 2));
        mill(Material.BLAZE_ROD, 40, out(Material.BLAZE_POWDER, 3), out(Material.BLAZE_POWDER, 1, 0.25));
        mill(Material.CLAY, 30, out(Material.CLAY_BALL, 4));
        mill(Material.GLOWSTONE, 30, out(Material.GLOWSTONE_DUST, 4));
        for (Material ore : List.of(Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE))
            mill(ore, 80, out(Material.RAW_IRON, 2), out(Material.RAW_IRON, 1, 0.3));
        for (Material ore : List.of(Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE))
            mill(ore, 80, out(Material.RAW_GOLD, 2), out(Material.RAW_GOLD, 1, 0.3));
        for (Material ore : List.of(Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE))
            mill(ore, 80, out(Material.RAW_COPPER, 6), out(Material.RAW_COPPER, 2, 0.3));
        for (Material ore : List.of(Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE))
            mill(ore, 60, out(Material.COAL, 2), out(Material.COAL, 1, 0.3));
        for (Material ore : List.of(Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE))
            mill(ore, 80, out(Material.LAPIS_LAZULI, 10));
        for (Material ore : List.of(Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE))
            mill(ore, 80, out(Material.REDSTONE, 6), out(Material.REDSTONE, 2, 0.5));
        mill(Material.NETHER_QUARTZ_ORE, 60, out(Material.QUARTZ, 2), out(Material.QUARTZ, 1, 0.5));
        mill(Material.NETHER_GOLD_ORE, 60, out(Material.GOLD_NUGGET, 8));
        Object[][] dyes = {
                {Material.DANDELION, Material.YELLOW_DYE, 2}, {Material.POPPY, Material.RED_DYE, 2},
                {Material.BLUE_ORCHID, Material.LIGHT_BLUE_DYE, 2}, {Material.ALLIUM, Material.MAGENTA_DYE, 2},
                {Material.AZURE_BLUET, Material.LIGHT_GRAY_DYE, 2}, {Material.RED_TULIP, Material.RED_DYE, 2},
                {Material.ORANGE_TULIP, Material.ORANGE_DYE, 2}, {Material.WHITE_TULIP, Material.LIGHT_GRAY_DYE, 2},
                {Material.PINK_TULIP, Material.PINK_DYE, 2}, {Material.OXEYE_DAISY, Material.LIGHT_GRAY_DYE, 2},
                {Material.CORNFLOWER, Material.BLUE_DYE, 2}, {Material.LILY_OF_THE_VALLEY, Material.WHITE_DYE, 2},
                {Material.WITHER_ROSE, Material.BLACK_DYE, 2}, {Material.SUNFLOWER, Material.YELLOW_DYE, 4},
                {Material.LILAC, Material.MAGENTA_DYE, 4}, {Material.ROSE_BUSH, Material.RED_DYE, 4},
                {Material.PEONY, Material.PINK_DYE, 4}, {Material.COCOA_BEANS, Material.BROWN_DYE, 2},
                {Material.INK_SAC, Material.BLACK_DYE, 2}, {Material.LAPIS_LAZULI, Material.BLUE_DYE, 2},
        };
        for (Object[] d : dyes) mill((Material) d[0], 20, out((Material) d[1], (Integer) d[2]));
        for (Material m : Material.values()) {
            if (m.name().startsWith("LEGACY_")) continue;
            if (m.name().endsWith("_WOOL")) mill(m, 30, out(Material.STRING, 4));
        }

        // --- Crushing wheels: everything the mill does, ores with a better yield and a
        // little stone, plus some things only the wheels can break down.
        for (Map.Entry<Material, MillRecipe> e : MILL.entrySet()) {
            List<Output> outs = new ArrayList<>(e.getValue().outputs());
            String name = e.getKey().name();
            if (name.endsWith("_ORE")) {
                outs.add(new Output(outs.getFirst().stack(), 0.5));
                Material stone = name.startsWith("DEEPSLATE_") ? Material.COBBLED_DEEPSLATE
                        : name.startsWith("NETHER_") ? Material.NETHERRACK : Material.COBBLESTONE;
                outs.add(out(stone, 1, 0.12));
            }
            CRUSH.put(e.getKey(), outs);
        }
        for (Material ore : List.of(Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE))
            crush(ore, out(Material.DIAMOND, 1), out(Material.DIAMOND, 1, 0.5), out(stoneOf(ore), 1, 0.12));
        for (Material ore : List.of(Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE))
            crush(ore, out(Material.EMERALD, 1), out(Material.EMERALD, 1, 0.5), out(stoneOf(ore), 1, 0.12));
        crush(Material.ANCIENT_DEBRIS, out(Material.NETHERITE_SCRAP, 1), out(Material.NETHERITE_SCRAP, 1, 0.1));
        crush(Material.RAW_IRON, out(Material.IRON_NUGGET, 9), out(Material.IRON_NUGGET, 3, 0.5));
        crush(Material.RAW_GOLD, out(Material.GOLD_NUGGET, 9), out(Material.GOLD_NUGGET, 3, 0.5));
        crush(Material.RAW_COPPER, out(Material.COPPER_NUGGET, 9), out(Material.COPPER_NUGGET, 3, 0.5));
        crush(Material.DEEPSLATE, out(Material.COBBLED_DEEPSLATE, 1));
        crush(Material.COBBLED_DEEPSLATE, out(Material.GRAVEL, 1));
        crush(Material.STONE, out(Material.COBBLESTONE, 1));
        crush(Material.TUFF, out(Material.GRAVEL, 1), out(Material.FLINT, 1, 0.15));
        crush(Material.PRISMARINE, out(Material.PRISMARINE_SHARD, 4), out(Material.PRISMARINE_CRYSTALS, 1, 0.25));
        crush(Material.PRISMARINE_BRICKS, out(Material.PRISMARINE_SHARD, 9));
        crush(Material.SEA_LANTERN, out(Material.PRISMARINE_CRYSTALS, 5), out(Material.PRISMARINE_SHARD, 4));
        crush(Material.QUARTZ_BLOCK, out(Material.QUARTZ, 4));
        crush(Material.AMETHYST_BLOCK, out(Material.AMETHYST_SHARD, 4));
        crush(Material.BONE_BLOCK, out(Material.BONE_MEAL, 9), out(Material.BONE_MEAL, 3, 0.5));

        // --- Power press
        PRESS.put(Material.IRON_INGOT, new PressRecipe(1, KItem.IRON_SHEET.stack()));
        PRESS.put(Material.COPPER_INGOT, new PressRecipe(1, KItem.COPPER_SHEET.stack()));
        PRESS.put(Material.GOLD_INGOT, new PressRecipe(1, KItem.GOLD_SHEET.stack()));
        PRESS.put(Material.IRON_NUGGET, new PressRecipe(9, new ItemStack(Material.IRON_INGOT)));
        PRESS.put(Material.GOLD_NUGGET, new PressRecipe(9, new ItemStack(Material.GOLD_INGOT)));
        PRESS.put(Material.COPPER_NUGGET, new PressRecipe(9, new ItemStack(Material.COPPER_INGOT)));
        PRESS.put(Material.SUGAR_CANE, new PressRecipe(1, new ItemStack(Material.PAPER)));
        PRESS.put(Material.SNOWBALL, new PressRecipe(4, new ItemStack(Material.SNOW_BLOCK)));
        PRESS.put(Material.CLAY_BALL, new PressRecipe(4, new ItemStack(Material.CLAY)));
        PRESS.put(Material.WHEAT, new PressRecipe(9, new ItemStack(Material.HAY_BLOCK)));
        PRESS.put(Material.DRIED_KELP, new PressRecipe(9, new ItemStack(Material.DRIED_KELP_BLOCK)));
        PRESS.put(Material.MELON_SLICE, new PressRecipe(9, new ItemStack(Material.MELON)));

        // --- Fan washing (air blown through water)
        WASH.put(Material.GRAVEL, List.of(out(Material.FLINT, 1), out(Material.IRON_NUGGET, 1, 0.12)));
        WASH.put(Material.SAND, List.of(out(Material.CLAY_BALL, 1, 0.25), out(Material.GOLD_NUGGET, 1, 0.04)));
        WASH.put(Material.RED_SAND, List.of(out(Material.GOLD_NUGGET, 3, 0.12), out(Material.DEAD_BUSH, 1, 0.05)));
        WASH.put(Material.SOUL_SAND, List.of(out(Material.QUARTZ, 2, 0.25), out(Material.GOLD_NUGGET, 1, 0.1)));
        WASH.put(Material.MAGMA_BLOCK, List.of(out(Material.OBSIDIAN, 1)));
        for (Material m : Material.values()) {
            String n = m.name();
            if (n.startsWith("LEGACY_")) continue;
            if (n.endsWith("_CONCRETE_POWDER")) {
                Material concrete = Material.matchMaterial(n.substring(0, n.length() - "_POWDER".length()));
                if (concrete != null) WASH.put(m, List.of(out(concrete, 1)));
            } else if (n.endsWith("_WOOL") && m != Material.WHITE_WOOL) {
                WASH.put(m, List.of(out(Material.WHITE_WOOL, 1)));
            }
        }

        // --- Fan smelting reuses the furnace recipes
        Iterator<Recipe> it = Bukkit.recipeIterator();
        while (it.hasNext()) {
            Recipe r = it.next();
            if (r instanceof FurnaceRecipe fr && fr.getInputChoice() instanceof RecipeChoice.MaterialChoice mc) {
                for (Material m : mc.getChoices()) SMELT.putIfAbsent(m, fr.getResult());
            }
            // --- Saw: whatever a crafting table turns into planks from one log, half as much again
            if (r instanceof ShapelessRecipe sr && sr.getChoiceList().size() == 1
                    && Tag.PLANKS.isTagged(sr.getResult().getType())
                    && sr.getChoiceList().getFirst() instanceof RecipeChoice.MaterialChoice mc) {
                ItemStack out = sr.getResult().asQuantity(sr.getResult().getAmount() * 3 / 2);
                for (Material m : mc.getChoices()) SAW.putIfAbsent(m, new SawRecipe(out));
            }
        }
    }

    private static boolean vanilla(ItemStack s) {
        return s != null && !s.isEmpty() && KItem.of(s) == null;
    }

    public static MillRecipe mill(ItemStack s) {
        return vanilla(s) ? MILL.get(s.getType()) : null;
    }

    /** What crushing wheels turn one of {@code s} into, or null. */
    public static List<Output> crush(ItemStack s) {
        return vanilla(s) ? CRUSH.get(s.getType()) : null;
    }

    public static PressRecipe press(ItemStack s) {
        return vanilla(s) ? PRESS.get(s.getType()) : null;
    }

    public static List<Output> wash(ItemStack s) {
        return vanilla(s) ? WASH.get(s.getType()) : null;
    }

    public static SawRecipe saw(ItemStack s) {
        return vanilla(s) ? SAW.get(s.getType()) : null;
    }

    public static ItemStack smelt(ItemStack s) {
        return vanilla(s) ? SMELT.get(s.getType()) : null;
    }

    /** Rolls {@code outputs} {@code times} times and returns stacks no bigger than their max size. */
    public static List<ItemStack> roll(List<Output> outputs, int times) {
        List<ItemStack> result = new ArrayList<>();
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (Output o : outputs) {
            int total = 0;
            for (int i = 0; i < times; i++) if (o.chance() >= 1 || rng.nextDouble() < o.chance()) total += o.stack().getAmount();
            result.addAll(split(o.stack(), total));
        }
        return result;
    }

    public static List<ItemStack> split(ItemStack template, int total) {
        List<ItemStack> out = new ArrayList<>();
        int max = template.getMaxStackSize();
        while (total > 0) {
            int n = Math.min(max, total);
            out.add(template.asQuantity(n));
            total -= n;
        }
        return out;
    }
}
