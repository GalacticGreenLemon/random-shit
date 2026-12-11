package dev.kinetic.item;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapelessRecipe;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/**
 * What a mixer can make: every shapeless crafting recipe with two or more
 * ingredients (dyes, concrete powder, books, fire charges, stews...), the
 * plugin's own included. Read from the server's recipe list the first time
 * it's needed.
 */
public final class Mixing {
    /** One recipe: what goes in (one item per choice) and what comes out. */
    public record Recipe(List<RecipeChoice> ingredients, ItemStack result) {
    }

    private static List<Recipe> recipes;

    private Mixing() {
    }

    /** Forgets the recipe list (other plugins may have added recipes since). */
    public static void reset() {
        recipes = null;
    }

    private static List<Recipe> recipes() {
        if (recipes != null) return recipes;
        List<Recipe> out = new ArrayList<>();
        for (Iterator<org.bukkit.inventory.Recipe> it = Bukkit.recipeIterator(); it.hasNext(); ) {
            org.bukkit.inventory.Recipe r = it.next();
            if (!(r instanceof ShapelessRecipe s)) continue;
            List<RecipeChoice> choices = s.getChoiceList();
            if (choices.size() < 2 || s.getResult().getType().isAir()) continue;
            out.add(new Recipe(List.copyOf(choices), s.getResult().clone()));
        }
        // A few that crafting can't do, needing water.
        out.add(withWater(Material.DIRT, 4, new ItemStack(Material.MUD, 4)));
        out.add(withWater(List.of(Material.SAND, Material.SAND, Material.GRAVEL, Material.GRAVEL), new ItemStack(Material.CLAY_BALL, 4)));
        // The most ingredients first, so a recipe that uses everything wins over one using part of it.
        out.sort(Comparator.comparingInt((Recipe r) -> -r.ingredients().size()));
        recipes = out;
        return out;
    }

    private static Recipe withWater(Material item, int count, ItemStack result) {
        List<Material> items = new ArrayList<>();
        for (int i = 0; i < count; i++) items.add(item);
        return withWater(items, result);
    }

    private static Recipe withWater(List<Material> items, ItemStack result) {
        List<RecipeChoice> choices = new ArrayList<>();
        for (Material m : items) choices.add(new RecipeChoice.MaterialChoice(m));
        choices.add(new RecipeChoice.MaterialChoice(Material.WATER_BUCKET));
        return new Recipe(List.copyOf(choices), result);
    }

    /** The first recipe {@code inputs} can make, or null. */
    public static Recipe find(List<ItemStack> inputs) {
        for (Recipe r : recipes()) if (match(r, inputs) != null) return r;
        return null;
    }

    /**
     * How many of each input stack one batch of {@code r} uses, or null if
     * the inputs can't make it.
     */
    public static int[] match(Recipe r, List<ItemStack> inputs) {
        int[] used = new int[inputs.size()];
        for (RecipeChoice choice : r.ingredients()) {
            boolean found = false;
            for (int i = 0; i < inputs.size(); i++) {
                ItemStack s = inputs.get(i);
                if (s == null || s.getAmount() - used[i] <= 0 || !accepts(choice, s)) continue;
                used[i]++;
                found = true;
                break;
            }
            if (!found) return null;
        }
        return used;
    }

    /** Whether a choice takes this stack. Plugin items only count where a recipe asks for them exactly. */
    private static boolean accepts(RecipeChoice choice, ItemStack s) {
        if (KItem.of(s) != null && !(choice instanceof RecipeChoice.ExactChoice)) return false;
        return choice.test(s);
    }

    /** What's left behind after an ingredient is used up (a bucket from a milk bucket, a bottle from honey). */
    public static ItemStack remainder(ItemStack ingredient) {
        Material left = ingredient.getType().getCraftingRemainingItem();
        return left == null || left.isAir() ? null : new ItemStack(left);
    }
}
