package dev.kinetic.item;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.recipe.CraftingBookCategory;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Crafting-table recipes for the custom items. */
public final class Recipes {
    private static final List<NamespacedKey> KEYS = new ArrayList<>();

    private Recipes() {
    }

    public static List<NamespacedKey> keys() {
        return KEYS;
    }

    /** Whether a recipe is one of this plugin's (they may use its items as ingredients). */
    public static boolean ours(NamespacedKey key) {
        return KEYS.contains(key);
    }

    private static RecipeChoice exact(KItem item) {
        return new RecipeChoice.ExactChoice(item.stack());
    }

    private static RecipeChoice mat(Material m) {
        return new RecipeChoice.MaterialChoice(m);
    }

    private static void shaped(Plugin plugin, KItem result, int amount, String[] shape, Map<Character, RecipeChoice> ingredients) {
        NamespacedKey key = new NamespacedKey(plugin, result.id());
        ShapedRecipe r = new ShapedRecipe(key, result.stack(amount));
        r.shape(shape);
        ingredients.forEach(r::setIngredient);
        r.setCategory(CraftingBookCategory.MISC);
        r.setGroup("kinetic");
        add(r, key);
    }

    private static void shapeless(Plugin plugin, KItem result, int amount, RecipeChoice... ingredients) {
        NamespacedKey key = new NamespacedKey(plugin, result.id());
        ShapelessRecipe r = new ShapelessRecipe(key, result.stack(amount));
        for (RecipeChoice c : ingredients) r.addIngredient(c);
        r.setCategory(CraftingBookCategory.MISC);
        r.setGroup("kinetic");
        add(r, key);
    }

    private static void add(Recipe r, NamespacedKey key) {
        Bukkit.removeRecipe(key);
        Bukkit.addRecipe(r);
        KEYS.add(key);
    }

    public static void register(Plugin plugin) {
        KEYS.clear();
        RecipeChoice planks = new RecipeChoice.MaterialChoice(Tag.PLANKS);
        RecipeChoice casing = exact(KItem.MACHINE_CASING);
        RecipeChoice shaft = exact(KItem.SHAFT);
        RecipeChoice cog = exact(KItem.COGWHEEL);

        shaped(plugin, KItem.MACHINE_CASING, 2, new String[]{"NPN", "PAP", "NPN"},
                Map.of('N', mat(Material.IRON_NUGGET), 'P', planks, 'A', mat(Material.ANDESITE)));
        shapeless(plugin, KItem.DEPOT, 1, casing, mat(Material.SMOOTH_STONE_SLAB));
        shaped(plugin, KItem.BASIN, 1, new String[]{"A A", "AXA"},
                Map.of('A', mat(Material.ANDESITE), 'X', exact(KItem.IRON_SHEET)));
        shaped(plugin, KItem.DEPLOYER, 1, new String[]{"S", "C", "K"},
                Map.of('S', shaft, 'C', casing, 'K', exact(KItem.COPPER_SHEET)));
        shaped(plugin, KItem.HARVESTER, 1, new String[]{"XXX", "XCX"},
                Map.of('X', exact(KItem.IRON_SHEET), 'C', casing));
        shaped(plugin, KItem.MIXER, 1, new String[]{"G", "C", "X"},
                Map.of('G', cog, 'C', casing, 'X', exact(KItem.IRON_SHEET)));
        shaped(plugin, KItem.SHAFT, 8, new String[]{"I", "I"}, Map.of('I', mat(Material.IRON_INGOT)));
        shaped(plugin, KItem.COGWHEEL, 2, new String[]{" P ", "PSP", " P "}, Map.of('P', planks, 'S', shaft));
        shaped(plugin, KItem.LARGE_COGWHEEL, 1, new String[]{" P ", "PCP", " P "}, Map.of('P', planks, 'C', cog));
        shapeless(plugin, KItem.GEARBOX, 1, casing, cog);
        shapeless(plugin, KItem.CLUTCH, 1, casing, shaft, mat(Material.REDSTONE));
        shapeless(plugin, KItem.GEARSHIFT, 1, casing, cog, mat(Material.REDSTONE));
        shapeless(plugin, KItem.SPEEDOMETER, 1, casing, shaft, mat(Material.COMPASS));
        shapeless(plugin, KItem.STRESSOMETER, 1, exact(KItem.SPEEDOMETER), exact(KItem.IRON_SHEET));
        shaped(plugin, KItem.HAND_CRANK, 1, new String[]{"PPP", "  S"}, Map.of('P', planks, 'S', shaft));
        shaped(plugin, KItem.WATER_WHEEL, 1, new String[]{"PPP", "PSP", "PPP"}, Map.of('P', planks, 'S', shaft));
        shaped(plugin, KItem.LARGE_WATER_WHEEL, 1, new String[]{"PLP", "LWL", "PLP"},
                Map.of('P', planks, 'L', new RecipeChoice.MaterialChoice(Tag.LOGS), 'W', exact(KItem.WATER_WHEEL)));
        shaped(plugin, KItem.WINDMILL, 1, new String[]{"L", "C", "S"},
                Map.of('L', new RecipeChoice.MaterialChoice(Tag.WOODEN_SLABS), 'C', casing, 'S', shaft));
        shaped(plugin, KItem.SAIL, 2, new String[]{"SWS"},
                Map.of('S', mat(Material.STICK), 'W', new RecipeChoice.MaterialChoice(Tag.WOOL)));
        shaped(plugin, KItem.MECHANICAL_BEARING, 1, new String[]{"X", "C", "S"},
                Map.of('X', exact(KItem.IRON_SHEET), 'C', casing, 'S', shaft));
        shaped(plugin, KItem.CRUSHING_WHEEL, 2, new String[]{"XCX", "CSC", "XCX"},
                Map.of('X', exact(KItem.IRON_SHEET), 'C', mat(Material.COBBLESTONE), 'S', shaft));
        shapeless(plugin, KItem.MILL, 1, mat(Material.GRINDSTONE), casing, cog);
        shaped(plugin, KItem.PRESS, 1, new String[]{"S", "C", "B"},
                Map.of('S', shaft, 'C', casing, 'B', mat(Material.IRON_BLOCK)));
        shaped(plugin, KItem.DRILL, 1, new String[]{" X ", "XIX", " C "},
                Map.of('X', exact(KItem.IRON_SHEET), 'I', mat(Material.IRON_INGOT), 'C', casing));
        shaped(plugin, KItem.SAW, 1, new String[]{" X ", "XSX", " C "},
                Map.of('X', exact(KItem.IRON_SHEET), 'S', shaft, 'C', casing));
        shaped(plugin, KItem.FUNNEL, 2, new String[]{"X", "K"},
                Map.of('X', exact(KItem.IRON_SHEET), 'K', mat(Material.DRIED_KELP)));
        shaped(plugin, KItem.MECHANICAL_ARM, 1, new String[]{"NPN", " S ", " C "},
                Map.of('N', mat(Material.IRON_NUGGET), 'P', exact(KItem.COPPER_SHEET), 'S', shaft, 'C', casing));
        shaped(plugin, KItem.ITEM_VAULT, 1, new String[]{"X", "B", "X"},
                Map.of('X', exact(KItem.IRON_SHEET), 'B', mat(Material.BARREL)));
        shaped(plugin, KItem.FAN, 1, new String[]{" X ", "XSX", " C "},
                Map.of('X', exact(KItem.COPPER_SHEET), 'S', shaft, 'C', casing));
        shaped(plugin, KItem.CONVEYOR, 4, new String[]{"KKK", "SCS"},
                Map.of('K', mat(Material.DRIED_KELP), 'S', shaft, 'C', casing));
        shaped(plugin, KItem.CART_ASSEMBLER, 1, new String[]{"R", "C", "X"},
                Map.of('R', mat(Material.RAIL), 'C', casing, 'X', mat(Material.REDSTONE)));
        shaped(plugin, KItem.MECHANICAL_PISTON, 1, new String[]{"P", "C", "S"},
                Map.of('P', mat(Material.PISTON), 'C', casing, 'S', shaft));
        shaped(plugin, KItem.PISTON_POLE, 4, new String[]{"I", "P", "I"},
                Map.of('I', mat(Material.IRON_INGOT), 'P', planks));
        shaped(plugin, KItem.ROPE_PULLEY, 1, new String[]{"C", "W", "X"},
                Map.of('C', casing, 'W', new RecipeChoice.MaterialChoice(Tag.WOOL), 'X', exact(KItem.IRON_SHEET)));
        shaped(plugin, KItem.GANTRY_SHAFT, 4, new String[]{"X", "S", "X"},
                Map.of('X', exact(KItem.IRON_SHEET), 'S', shaft));
        shaped(plugin, KItem.GANTRY_CARRIAGE, 1, new String[]{"L", "C", "G"},
                Map.of('L', new RecipeChoice.MaterialChoice(Tag.WOODEN_SLABS), 'C', casing, 'G', cog));
        shaped(plugin, KItem.CHASSIS, 4, new String[]{"L", "C", "L"},
                Map.of('L', new RecipeChoice.MaterialChoice(Tag.LOGS), 'C', casing));
        shapeless(plugin, KItem.SUPER_GLUE, 1, mat(Material.SLIME_BALL), mat(Material.SLIME_BALL), exact(KItem.IRON_SHEET));
        shaped(plugin, KItem.WRENCH, 1, new String[]{"N N", " I ", " S "},
                Map.of('N', mat(Material.IRON_NUGGET), 'I', mat(Material.IRON_INGOT), 'S', mat(Material.STICK)));

        NamespacedKey guide = new NamespacedKey(plugin, "guide");
        ShapelessRecipe g = new ShapelessRecipe(guide, Guide.light());
        g.addIngredient(mat(Material.BOOK));
        g.addIngredient(cog);
        g.setCategory(CraftingBookCategory.MISC);
        g.setGroup("kinetic");
        add(g, guide);
    }

    public static void unregister() {
        for (NamespacedKey key : KEYS) Bukkit.removeRecipe(key);
        KEYS.clear();
    }
}
