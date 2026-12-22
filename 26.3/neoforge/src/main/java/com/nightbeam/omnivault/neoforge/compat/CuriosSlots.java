package com.nightbeam.omnivault.neoforge.compat;

import com.nightbeam.omnivault.backpack.AccessorySlots;
import com.nightbeam.omnivault.backpack.Backpacks;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.SlotResult;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Backpacks in Curios slots (its Back slot by default). Only loaded when Curios is installed. */
public class CuriosSlots extends AccessorySlots {
    public static final String MOD_ID = "curios";

    public CuriosSlots() {
        // Curios calls inventoryTick on the items in its slots.
        super(MOD_ID, true);
    }

    @Override
    public List<Worn> worn(LivingEntity entity) {
        Optional<ICuriosItemHandler> curios = CuriosApi.getCuriosInventory(entity);
        if (curios.isEmpty()) {
            return List.of();
        }
        List<Worn> worn = new ArrayList<>();
        for (SlotResult result : curios.get().findCurios(Backpacks::isBackpack)) {
            SlotContext slot = result.slotContext();
            if (!slot.cosmetic()) {
                worn.add(worn(slot.identifier(), slot.index(), result.stack(), slot.visible()));
            }
        }
        return worn;
    }

    @Override
    public boolean equip(LivingEntity entity, ItemStack backpack) {
        Optional<ICuriosItemHandler> curios = CuriosApi.getCuriosInventory(entity);
        if (curios.isEmpty()) {
            return false;
        }
        if (curios.get().getCurios().isEmpty()) {
            // Curios hands out its slots when a player joins; an entity that never did has none yet.
            curios.get().reset();
        }
        for (ICurioStacksHandler slots : curios.get().getCurios().values()) {
            IDynamicStackHandler stacks = slots.getStacks();
            for (int i = 0; i < stacks.getSlots(); i++) {
                if (stacks.getStackInSlot(i).isEmpty() && stacks.isItemValid(i, backpack)) {
                    stacks.setStackInSlot(i, backpack);
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    protected ItemStack stack(LivingEntity entity, String slot, int index) {
        return CuriosApi.getCuriosInventory(entity)
                .flatMap(curios -> curios.findCurio(slot, index))
                .map(SlotResult::stack)
                .orElse(ItemStack.EMPTY);
    }
}
