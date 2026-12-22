package com.nightbeam.omnivault.compat.trinkets;

import com.nightbeam.omnivault.backpack.AccessorySlots;
import com.nightbeam.omnivault.backpack.Backpacks;
import eu.pb4.trinkets.api.TrinketInventory;
import eu.pb4.trinkets.api.TrinketSlotAccess;
import eu.pb4.trinkets.api.TrinketSlotUtils;
import eu.pb4.trinkets.api.TrinketsApi;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Backpacks in Trinkets Updated slots (its chest/back slot by default). The same mod runs on Fabric and NeoForge.
 * Only loaded when it is installed.
 */
public class TrinketsSlots extends AccessorySlots {
    public static final String MOD_ID = "trinkets_updated";

    public TrinketsSlots() {
        super("trinkets", false);
    }

    @Override
    public List<Worn> worn(LivingEntity entity) {
        List<Worn> worn = new ArrayList<>();
        for (TrinketSlotAccess slot : TrinketsApi.getAttachment(entity).equipped(Backpacks::isBackpack, false)) {
            if (!slot.cosmetic()) {
                worn.add(worn(slot.slotType().getId(), slot.index(), slot.get(), slot.isVisible()));
            }
        }
        return worn;
    }

    @Override
    public boolean equip(LivingEntity entity, ItemStack backpack) {
        for (TrinketInventory inventory : TrinketsApi.getAttachment(entity).getInventories().values()) {
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                TrinketSlotAccess slot = new TrinketSlotAccess(inventory, i);
                if (slot.get().isEmpty() && TrinketSlotUtils.mayPlace(slot, backpack)) {
                    return slot.set(backpack);
                }
            }
        }
        return false;
    }

    @Override
    protected ItemStack stack(LivingEntity entity, String slot, int index) {
        TrinketSlotAccess access = TrinketsApi.getAttachment(entity).getSlotAccess(slot, index);
        return access == null ? ItemStack.EMPTY : access.get();
    }
}
