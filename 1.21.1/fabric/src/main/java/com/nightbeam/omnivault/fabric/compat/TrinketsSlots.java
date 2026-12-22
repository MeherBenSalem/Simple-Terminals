package com.nightbeam.omnivault.fabric.compat;

import com.nightbeam.omnivault.backpack.AccessorySlots;
import com.nightbeam.omnivault.backpack.Backpacks;
import dev.emi.trinkets.TrinketSlot;
import dev.emi.trinkets.api.SlotReference;
import dev.emi.trinkets.api.TrinketComponent;
import dev.emi.trinkets.api.TrinketInventory;
import dev.emi.trinkets.api.TrinketsApi;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Backpacks in Trinkets slots (its chest/back slot by default). Only loaded when Trinkets is installed. */
public class TrinketsSlots extends AccessorySlots {
    public static final String MOD_ID = "trinkets";

    public TrinketsSlots() {
        super(MOD_ID, false);
    }

    @Override
    public List<Worn> worn(LivingEntity entity) {
        Optional<TrinketComponent> trinkets = TrinketsApi.getTrinketComponent(entity);
        if (trinkets.isEmpty()) {
            return List.of();
        }
        List<Worn> worn = new ArrayList<>();
        trinkets.get().getInventory().forEach((group, slots) -> slots.forEach((slot, inventory) -> {
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                ItemStack stack = inventory.getItem(i);
                if (Backpacks.isBackpack(stack)) {
                    worn.add(worn(group + "/" + slot, i, stack, true));
                }
            }
        }));
        return worn;
    }

    @Override
    public boolean equip(LivingEntity entity, ItemStack backpack) {
        Optional<TrinketComponent> trinkets = TrinketsApi.getTrinketComponent(entity);
        if (trinkets.isEmpty()) {
            return false;
        }
        for (Map<String, TrinketInventory> group : trinkets.get().getInventory().values()) {
            for (TrinketInventory inventory : group.values()) {
                for (int i = 0; i < inventory.getContainerSize(); i++) {
                    if (inventory.getItem(i).isEmpty() && TrinketSlot.canInsert(backpack, new SlotReference(inventory, i), entity)) {
                        inventory.setItem(i, backpack);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    protected ItemStack stack(LivingEntity entity, String slot, int index) {
        String[] path = slot.split("/", 2);
        Optional<TrinketComponent> trinkets = TrinketsApi.getTrinketComponent(entity);
        if (path.length != 2 || trinkets.isEmpty()) {
            return ItemStack.EMPTY;
        }
        TrinketInventory inventory = trinkets.get().getInventory().getOrDefault(path[0], Map.of()).get(path[1]);
        return inventory != null && index >= 0 && index < inventory.getContainerSize() ? inventory.getItem(index) : ItemStack.EMPTY;
    }
}
