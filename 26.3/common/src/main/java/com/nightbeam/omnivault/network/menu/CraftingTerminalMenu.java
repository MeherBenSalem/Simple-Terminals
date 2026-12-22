package com.nightbeam.omnivault.network.menu;

import com.nightbeam.omnivault.network.NetworkConfig;
import com.nightbeam.omnivault.network.NetworkContent;
import com.nightbeam.omnivault.network.StorageNetwork;
import com.nightbeam.omnivault.storage.ItemKey;
import com.nightbeam.omnivault.util.RecipeChoices;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A terminal with a 3×3 crafting grid. After every craft the grid refills itself from the
 * network, so shift-clicking the result keeps crafting: up to one stack of the result, or, with
 * {@code shiftClickCraftsOneStack} off, as many as the network can supply.
 */
public class CraftingTerminalMenu extends TerminalMenu {
    public static final int CRAFT_X = 26;
    public static final int RESULT_X = 120;
    public static final int BUTTON_CLEAR = 0;
    public static final int BUTTON_NEXT_RECIPE = 1;
    public static final int BUTTON_PREVIOUS_RECIPE = 2;

    private final CraftingContainer craftSlots;
    private final ResultContainer resultSlots = new ResultContainer();
    /** Which recipe to use when several fit the grid. */
    private final RecipeChoices choices = new RecipeChoices();
    private final boolean persistent;
    private final int craftStart;
    private final int resultIndex;
    private boolean refilling;
    /** Result items a shift-click may still craft, or -1 when not limited. */
    private int quickCraftLeft = -1;

    public static CraftingTerminalMenu client(int containerId, Inventory inventory, RegistryFriendlyByteBuf data) {
        return new CraftingTerminalMenu(containerId, inventory, null);
    }

    public CraftingTerminalMenu(int containerId, Inventory inventory, @Nullable TerminalHost host) {
        super(NetworkContent.CRAFTING_TERMINAL_MENU.get(), containerId, inventory, host, 4);
        NonNullList<ItemStack> grid = host == null ? null : host.persistentCraftingGrid();
        this.persistent = grid != null;
        this.craftSlots = new GridCraftingContainer(this, 3, 3, grid != null ? grid : NonNullList.withSize(9, ItemStack.EMPTY));
        int top = craftTop();
        craftStart = slots.size();
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                addSlot(new Slot(craftSlots, column + row * 3, CRAFT_X + column * 18, top + row * 18));
            }
        }
        resultIndex = slots.size();
        addSlot(new TerminalResultSlot(inventory.player, craftSlots, resultSlots, RESULT_X, top + 18));
        addPlayerInventory(inventory, 8, playerInventoryY());
        choices.addTo(this::addDataSlot);
        if (host != null) {
            choices.pick(host.pickedRecipe());
        }
        if (!inventory.player.level().isClientSide()) {
            updateResult();
        }
    }

    public int craftTop() {
        return gridBottom() + 10;
    }

    @Override
    public int playerInventoryY() {
        return craftTop() + 3 * 18 + 18;
    }

    public int resultIndex() {
        return resultIndex;
    }

    public RecipeChoices choices() {
        return choices;
    }

    @Override
    public void slotsChanged(Container container) {
        super.slotsChanged(container);
        if (container == craftSlots && !refilling) {
            updateResult();
            if (host != null) {
                host.setChanged();
            }
        }
    }

    private void updateResult() {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        ItemStack result = choices.update(serverPlayer, craftSlots.asCraftInput(), resultSlots);
        resultSlots.setItem(0, result);
        setRemoteSlot(resultIndex, result);
        serverPlayer.connection.send(new net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket(containerId, incrementStateId(), resultIndex, result));
    }

    /** Puts one of each used ingredient back into slots the last craft emptied. */
    private void refill(ItemKey[] before) {
        StorageNetwork network = network();
        refilling = true;
        try {
            for (int i = 0; i < 9 && network != null && network.isActive(); i++) {
                if (before[i] != null && craftSlots.getItem(i).isEmpty()) {
                    ItemStack refill = network.extract(before[i], 1);
                    if (!refill.isEmpty()) {
                        craftSlots.setItem(i, refill);
                    }
                }
            }
        } finally {
            refilling = false;
        }
        updateResult();
        if (host != null) {
            host.setChanged();
        }
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == BUTTON_CLEAR) {
            clearGrid(player);
            return true;
        }
        if (id == BUTTON_NEXT_RECIPE || id == BUTTON_PREVIOUS_RECIPE) {
            choices.cycle(id == BUTTON_NEXT_RECIPE ? 1 : -1);
            savePick();
            updateResult();
            return true;
        }
        return false;
    }

    private void savePick() {
        if (host != null) {
            host.setPickedRecipe(choices.picked());
        }
    }

    private void clearGrid(Player player) {
        StorageNetwork network = network();
        for (int i = 0; i < 9; i++) {
            ItemStack stack = craftSlots.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            ItemStack rest = network != null ? network.insert(stack) : stack;
            if (!rest.isEmpty()) {
                player.getInventory().placeItemBackInInventory(rest, Prediction.SERVER_ONLY);
            }
            craftSlots.setItem(i, ItemStack.EMPTY);
        }
        updateResult();
    }

    /**
     * Fills the grid from a recipe viewer: the current grid goes back first, then each slot takes one
     * matching item from the network, or failing that from the player's inventory.
     *
     * @param recipeId the recipe that was asked for, used even if another one fits the same grid; may be empty
     */
    public void transferRecipe(Player player, List<List<ItemStack>> candidates, String recipeId) {
        clearGrid(player);
        if (!recipeId.isEmpty()) {
            choices.pick(recipeId);
            savePick();
        }
        StorageNetwork network = network();
        refilling = true;
        try {
            for (int i = 0; i < 9; i++) {
                for (ItemStack candidate : candidates.get(i)) {
                    ItemKey key = ItemKey.of(candidate);
                    if (key == null) {
                        continue;
                    }
                    ItemStack found = network != null && network.isActive() ? network.extract(key, 1) : ItemStack.EMPTY;
                    if (found.isEmpty()) {
                        found = takeFromInventory(player, key);
                    }
                    if (!found.isEmpty()) {
                        craftSlots.setItem(i, found);
                        break;
                    }
                }
            }
        } finally {
            refilling = false;
        }
        updateResult();
        if (host != null) {
            host.setChanged();
        }
    }

    private static ItemStack takeFromInventory(Player player, ItemKey key) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getNonEquipmentItems().size(); slot++) {
            ItemStack stack = inventory.getNonEquipmentItems().get(slot);
            if (key.matches(stack)) {
                return stack.split(1);
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!persistent && !player.level().isClientSide()) {
            clearGrid(player);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index == resultIndex) {
            Slot slot = slots.get(index);
            if (!slot.hasItem()) {
                return ItemStack.EMPTY;
            }
            ItemStack stack = slot.getItem();
            if (quickCraftLeft >= 0 && stack.getCount() > quickCraftLeft) {
                return ItemStack.EMPTY;
            }
            ItemStack original = stack.copy();
            stack.getItem().onCraftedBy(stack, player);
            if (!moveItemStackTo(stack, playerStart, playerEnd(), true)) {
                return ItemStack.EMPTY;
            }
            slot.onQuickCraft(stack, original);
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
            if (stack.getCount() == original.getCount()) {
                return ItemStack.EMPTY;
            }
            if (quickCraftLeft >= 0) {
                quickCraftLeft = Math.max(0, quickCraftLeft - original.getCount());
            }
            slot.onTake(player, stack);
            player.drop(stack, false, Prediction.SERVER_ONLY);
            return original;
        }
        if (index >= craftStart && index < resultIndex) {
            Slot slot = slots.get(index);
            ItemStack stack = slot.getItem();
            if (!stack.isEmpty() && !player.level().isClientSide()) {
                StorageNetwork network = network();
                ItemStack rest = network != null ? network.insert(stack.copy()) : stack.copy();
                if (!rest.isEmpty() && !moveItemStackTo(rest, playerStart, playerEnd(), false)) {
                    slot.set(rest);
                    return ItemStack.EMPTY;
                }
                slot.set(ItemStack.EMPTY);
            }
            return ItemStack.EMPTY;
        }
        return super.quickMoveStack(player, index);
    }

    /** Shift-clicking the result crafts up to one stack of it, unless the config says to craft everything. */
    @Override
    public void clicked(int slotId, int button, ContainerInput clickType, Player player) {
        if (slotId == resultIndex && clickType == ContainerInput.QUICK_MOVE && NetworkConfig.SHIFT_CRAFT_ONE_STACK.get()) {
            ItemStack result = slots.get(resultIndex).getItem();
            quickCraftLeft = result.isEmpty() ? 0 : Math.max(result.getMaxStackSize(), result.getCount());
            try {
                super.clicked(slotId, button, clickType, player);
            } finally {
                quickCraftLeft = -1;
            }
            return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.container != resultSlots && super.canTakeItemForPickAll(stack, slot);
    }

    private class TerminalResultSlot extends ResultSlot {
        TerminalResultSlot(Player player, CraftingContainer craftSlots, Container resultSlots, int x, int y) {
            super(player, craftSlots, resultSlots, 0, x, y);
        }

        @Override
        public void onTake(Player player, ItemStack stack) {
            ItemKey[] before = new ItemKey[9];
            for (int i = 0; i < 9; i++) {
                before[i] = ItemKey.of(craftSlots.getItem(i));
            }
            if (player.level().isClientSide()) {
                super.onTake(player, stack);
                return;
            }
            // Hold the result back until the grid is refilled: half-used grids can fit other recipes.
            refilling = true;
            try {
                if (choices.count() > 1) {
                    checkTakeAchievements(stack);
                    RecipeChoices.consume(craftSlots, choices.current(), player);
                } else {
                    super.onTake(player, stack);
                }
            } finally {
                refilling = false;
            }
            refill(before);
        }
    }
}
