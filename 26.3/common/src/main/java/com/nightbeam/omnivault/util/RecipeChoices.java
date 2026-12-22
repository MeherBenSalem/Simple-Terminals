package com.nightbeam.omnivault.util;

import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Lets the player pick when several crafting recipes fit the same grid, as happens in big modpacks.
 * A menu owns one, asks it for the result whenever the grid changes, and syncs {@link #addTo its two
 * numbers} so the screen can show "2/3". Without a pick the first recipe wins, exactly as in vanilla.
 *
 * <p>The pick is remembered by recipe id and used whenever that recipe fits again, so it survives the
 * grid emptying and refilling between crafts.
 */
public final class RecipeChoices {
    private final DataSlot count = DataSlot.standalone();
    private final DataSlot index = DataSlot.standalone();
    /** Id of the recipe the player picked, or empty for "whichever comes first". */
    private String picked = "";
    /** A result to pick the recipe of at the next update (when an encoded pattern is loaded), or empty. */
    private ItemStack wanted = ItemStack.EMPTY;
    private List<Choice> choices = List.of();

    // The recipes matching the last grid; crafting the same thing repeatedly doesn't search again.
    @Nullable
    private RecipeManager seenManager;
    private int seenWidth;
    private List<ItemStack> seenGrid = List.of();
    private List<RecipeHolder<CraftingRecipe>> seenMatches = List.of();

    private record Choice(String id, RecipeHolder<CraftingRecipe> recipe, ItemStack result) {
    }

    /** Syncs the number of choices and the current one with the client: pass the menu's {@code addDataSlot}. */
    public void addTo(Consumer<DataSlot> menu) {
        menu.accept(count);
        menu.accept(index);
    }

    /** How many different results the grid can make (either side). */
    public int count() {
        return count.get();
    }

    /** Which of them is selected, from 0 (either side). */
    public int index() {
        return index.get();
    }

    /** The selected recipe, or null when nothing fits (server). */
    @Nullable
    public RecipeHolder<CraftingRecipe> current() {
        return choices.isEmpty() ? null : choices.get(index.get()).recipe();
    }

    /** The picked recipe's id, to save with a terminal; empty for none. */
    public String picked() {
        return picked;
    }

    public void pick(String recipeId) {
        picked = recipeId;
    }

    /** Picks the recipe that makes {@code result} at the next update. */
    public void pickResult(ItemStack result) {
        wanted = result.copy();
    }

    /** Selects the next ({@code 1}) or previous ({@code -1}) recipe; the caller then updates its result. */
    public void cycle(int step) {
        if (choices.size() > 1) {
            picked = choices.get(Math.floorMod(index.get() + step, choices.size())).id();
        }
    }

    public void clear() {
        choices = List.of();
        count.set(0);
        index.set(0);
    }

    /**
     * The result for a grid, taking the player's pick into account; empty when no recipe fits.
     *
     * @param results the result container, which refuses recipes the player hasn't unlocked under the
     *                {@code doLimitedCrafting} game rule and records the used one; null to allow all
     */
    public ItemStack update(ServerPlayer player, CraftingInput input, @Nullable ResultContainer results) {
        List<Choice> found = new ArrayList<>();
        for (RecipeHolder<CraftingRecipe> recipe : matches(player, input)) {
            if (results != null && !results.setRecipeUsed(player, recipe)) {
                continue;
            }
            ItemStack result = recipe.value().assemble(input);
            if (result.isEmpty() || !result.isItemEnabled(player.level().enabledFeatures())) {
                continue;
            }
            add(found, new Choice(id(recipe), recipe, result));
        }
        if (!wanted.isEmpty()) {
            found.stream().filter(choice -> ItemStack.matches(choice.result(), wanted)).findFirst().ifPresent(choice -> picked = choice.id());
            wanted = ItemStack.EMPTY;
        }
        int selected = 0;
        for (int i = 0; i < found.size(); i++) {
            if (found.get(i).id().equals(picked)) {
                selected = i;
            }
        }
        choices = found;
        count.set(found.size());
        index.set(selected);
        if (found.isEmpty()) {
            return ItemStack.EMPTY;
        }
        Choice choice = found.get(selected);
        if (results != null) {
            results.setRecipeUsed(player, choice.recipe());
        }
        return choice.result().copy();
    }

    /** Recipes making the same thing are one choice; the picked one stands for them, else the first. */
    private void add(List<Choice> found, Choice choice) {
        for (int i = 0; i < found.size(); i++) {
            if (ItemStack.matches(found.get(i).result(), choice.result())) {
                if (choice.id().equals(picked)) {
                    found.set(i, choice);
                }
                return;
            }
        }
        found.add(choice);
    }

    private List<RecipeHolder<CraftingRecipe>> matches(ServerPlayer player, CraftingInput input) {
        RecipeManager manager = player.level().recipeAccess();
        // A /reload replaces the recipe manager or its recipes; an open grid then updates on its next change.
        if (manager != seenManager || input.width() != seenWidth || !sameItems(seenGrid, input.items())) {
            seenManager = manager;
            seenWidth = input.width();
            seenGrid = input.items().stream().map(ItemStack::copy).toList();
            seenMatches = matching(manager, input, player.level());
        }
        return seenMatches;
    }

    private static boolean sameItems(List<ItemStack> a, List<ItemStack> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!ItemStack.isSameItemSameComponents(a.get(i), b.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static String id(RecipeHolder<CraftingRecipe> recipe) {
        return recipe.id().identifier().toString();
    }

    /**
     * Takes one of each ingredient out of the grid and leaves the recipe's remainders (empty buckets...). Vanilla's
     * result slot does the same, but with the remainders of the first recipe that fits.
     */
    public static void consume(CraftingContainer grid, RecipeHolder<CraftingRecipe> recipe, Player player) {
        CraftingInput.Positioned positioned = grid.asPositionedCraftInput();
        CraftingInput input = positioned.input();
        NonNullList<ItemStack> remaining = recipe.value().getRemainingItems(input);
        for (int row = 0; row < input.height(); row++) {
            for (int column = 0; column < input.width(); column++) {
                int slot = positioned.left() + column + (positioned.top() + row) * grid.getWidth();
                replace(grid, slot, remaining.get(column + row * input.width()), player);
            }
        }
    }

    private static void replace(CraftingContainer grid, int slot, ItemStack remainder, Player player) {
        if (!grid.getItem(slot).isEmpty()) {
            grid.removeItem(slot, 1);
        }
        if (remainder.isEmpty()) {
            return;
        }
        ItemStack left = grid.getItem(slot);
        if (left.isEmpty()) {
            grid.setItem(slot, remainder);
        } else if (ItemStack.isSameItemSameComponents(left, remainder)) {
            remainder.grow(left.getCount());
            grid.setItem(slot, remainder);
        } else if (!player.getInventory().add(remainder)) {
            player.drop(remainder, false, Prediction.SERVER_ONLY);
        }
    }

    /** Every crafting recipe that fits a grid, in the order vanilla would try them. */
    @SuppressWarnings("unchecked")
    public static List<RecipeHolder<CraftingRecipe>> matching(RecipeManager manager, CraftingInput input, Level level) {
        if (input.isEmpty()) {
            return List.of();
        }
        List<RecipeHolder<CraftingRecipe>> out = new ArrayList<>();
        for (RecipeHolder<?> recipe : manager.getRecipes()) {
            if (recipe.value().getType() == RecipeType.CRAFTING && recipe.value() instanceof CraftingRecipe crafting && crafting.matches(input, level)) {
                out.add((RecipeHolder<CraftingRecipe>) recipe);
            }
        }
        return out;
    }
}
