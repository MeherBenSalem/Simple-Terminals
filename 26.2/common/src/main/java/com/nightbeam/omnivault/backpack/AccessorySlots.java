package com.nightbeam.omnivault.backpack;

import com.nightbeam.omnivault.OmniVaultCommon;
import com.nightbeam.omnivault.backpack.upgrade.BackpackUpgrades;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Extra equipment slots another mod gives players (Trinkets on Fabric, Curios on Forge and NeoForge), so a backpack
 * can be worn there and the chest slot stays free for a chestplate. Each loader registers the mods that are
 * installed; without any, nothing here does anything.
 */
public abstract class AccessorySlots {
    private static final List<AccessorySlots> REGISTERED = new ArrayList<>();
    private final String id;
    private final boolean ticksItems;

    /** A backpack worn in one of the slots. {@code visible} is false when the player hid that slot. */
    public record Worn(BackpackSource.Accessory source, ItemStack stack, boolean visible) {
    }

    /**
     * @param id         short name sent to clients to say whose slot an open backpack is in
     * @param ticksItems whether the mod already calls {@code inventoryTick} on the items in its slots
     */
    protected AccessorySlots(String id, boolean ticksItems) {
        this.id = id;
        this.ticksItems = ticksItems;
    }

    /** Every backpack the entity wears in this mod's slots (cosmetic slots don't count). */
    public abstract List<Worn> worn(LivingEntity entity);

    /** Puts a backpack in the first empty slot of this mod that accepts it; false if there is none. */
    public abstract boolean equip(LivingEntity entity, ItemStack backpack);

    /** The stack in one of this mod's slots, or {@link ItemStack#EMPTY} if there is no such slot any more. */
    protected abstract ItemStack stack(LivingEntity entity, String slot, int index);

    protected final Worn worn(String slot, int index, ItemStack stack, boolean visible) {
        return new Worn(new BackpackSource.Accessory(id, slot, index), stack, visible);
    }

    public final String id() {
        return id;
    }

    /** The installed mods with slots a backpack can be worn in. */
    public static List<AccessorySlots> registered() {
        return Collections.unmodifiableList(REGISTERED);
    }

    public static void register(AccessorySlots slots) {
        REGISTERED.add(slots);
    }

    static void init() {
        OmniVaultCommon.onServerTick(AccessorySlots::tick);
    }

    /** Every backpack the entity wears in another mod's slots. */
    public static List<Worn> allWorn(LivingEntity entity) {
        if (REGISTERED.isEmpty()) {
            return List.of();
        }
        List<Worn> worn = new ArrayList<>();
        for (AccessorySlots slots : REGISTERED) {
            worn.addAll(slots.worn(entity));
        }
        return worn;
    }

    /** The backpack to draw on the entity's back: the one in the chest slot, else one in a slot that isn't hidden. */
    public static ItemStack onBack(LivingEntity entity) {
        ItemStack chest = entity.getItemBySlot(EquipmentSlot.CHEST);
        if (Backpacks.isBackpack(chest)) {
            return chest;
        }
        for (Worn worn : allWorn(entity)) {
            if (worn.visible()) {
                return worn.stack();
            }
        }
        return ItemStack.EMPTY;
    }

    static ItemStack find(Player player, BackpackSource.Accessory source) {
        for (AccessorySlots slots : REGISTERED) {
            if (slots.id.equals(source.mod())) {
                return slots.stack(player, source.slot(), source.index());
            }
        }
        return ItemStack.EMPTY;
    }

    private static void tick(MinecraftServer server) {
        if (REGISTERED.isEmpty()) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isAlive() && player.level() instanceof ServerLevel level) {
                tickWorn(level, player);
            }
        }
    }

    /** Runs the upgrades of worn backpacks for mods that don't tick the items in their slots themselves. */
    public static void tickWorn(ServerLevel level, Player player) {
        for (AccessorySlots slots : REGISTERED) {
            if (!slots.ticksItems) {
                for (Worn worn : slots.worn(player)) {
                    BackpackUpgrades.tickCarried(worn.stack(), level, player);
                }
            }
        }
    }
}
