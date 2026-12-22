package com.nightbeam.omnivault.gametest;

import com.nightbeam.omnivault.backpack.AccessorySlots;
import com.nightbeam.omnivault.backpack.BackpackContent;
import com.nightbeam.omnivault.backpack.BackpackData;
import com.nightbeam.omnivault.backpack.BackpackMenu;
import com.nightbeam.omnivault.backpack.BackpackSource;
import com.nightbeam.omnivault.backpack.BackpackSummary;
import com.nightbeam.omnivault.backpack.BackpackTier;
import com.nightbeam.omnivault.backpack.Backpacks;
import com.nightbeam.omnivault.backpack.upgrade.BackpackUpgradeItem;
import com.nightbeam.omnivault.backpack.upgrade.BackpackUpgrades;
import com.nightbeam.omnivault.backpack.upgrade.UpgradeConfig;
import com.nightbeam.omnivault.backpack.upgrade.UpgradeType;
import com.nightbeam.omnivault.platform.Services;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * A backpack in another mod's back slot leaves the chest slot free and still opens and works. Runs with
 * {@code -PwithAccessories}, which installs those mods and names the ones that must be there.
 * On NeoForge it has a namespace of its own, so that run can leave the other tests out: their mock
 * players join the server, which fails with Curios installed.
 */
@GameTestHolder(AccessoryGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public class AccessoryGameTests {
    static final String NAMESPACE = "omnivault_accessories";
    /** The mods the run installed, e.g. "curios"; empty in a normal run, where there is nothing to check. */
    static final String EXPECTED = System.getProperty("omnivault.gametest.accessories", "");

    @GameTest(template = Templates.FLOOR)
    public static void backpackWorksInAccessorySlot(GameTestHelper helper) {
        List<String> installed = AccessorySlots.registered().stream().map(AccessorySlots::id).toList();
        for (String mod : EXPECTED.isEmpty() ? new String[0] : EXPECTED.split(",")) {
            check(helper, installed.contains(mod), mod + " should be installed, found " + installed);
        }
        for (AccessorySlots slots : AccessorySlots.registered()) {
            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            ItemStack worn = new ItemStack(BackpackContent.item(BackpackTier.IRON));
            ItemStack chestplate = new ItemStack(Items.IRON_CHESTPLATE);
            player.setItemSlot(EquipmentSlot.CHEST, chestplate);
            check(helper, !slots.equip(player, new ItemStack(Items.DIRT)), slots.id() + ": dirt went into a slot");
            check(helper, slots.equip(player, worn), slots.id() + ": no slot takes a backpack");
            check(helper, player.getItemBySlot(EquipmentSlot.CHEST) == chestplate, slots.id() + ": the chestplate moved");

            // The key opens the worn one first.
            player.getInventory().setItem(5, new ItemStack(BackpackContent.item(BackpackTier.LEATHER)));
            BackpackSource source = Backpacks.carried(player).get(0);
            check(helper, source instanceof BackpackSource.Accessory, slots.id() + ": the worn backpack isn't first: " + source);
            ItemStack inSlot = source.stack(player);
            check(helper, inSlot.is(BackpackContent.item(BackpackTier.IRON)), slots.id() + ": the slot holds " + inSlot);
            check(helper, AccessorySlots.onBack(player) == inSlot, slots.id() + ": it isn't drawn on the back");

            BackpackData data = Backpacks.data(helper.getLevel().getServer(), inSlot);
            UUID id = Backpacks.getId(source.stack(player));
            check(helper, id != null, slots.id() + ": the slot lost the backpack's UUID");
            BackpackMenu menu = new BackpackMenu(1, player.getInventory(), data, BackpackTier.IRON, source, id);
            check(helper, menu.stillValid(player), slots.id() + ": the open backpack closes");

            ItemStack card = new ItemStack(BackpackContent.upgrade(UpgradeType.PICKUP));
            BackpackUpgradeItem.setConfig(card, UpgradeConfig.DEFAULT.withFilter(0, new ItemStack(Items.COBBLESTONE)));
            data.upgrades().setItem(0, card);
            ItemStack rest = BackpackUpgrades.absorb(player, new ItemStack(Items.COBBLESTONE, 16));
            check(helper, rest.isEmpty() && data.items().getItem(0).getCount() == 16, slots.id() + ": the pickup upgrade didn't work");
        }
        helper.succeed();
    }

    /** Trinkets doesn't tick the items in its slots, so OmniVault does: the worn backpack's tooltip summary catches up. */
    @GameTest(template = Templates.FLOOR)
    public static void wornBackpacksTickInTrinkets(GameTestHelper helper) {
        // On NeoForge, Curios can't greet a mock player that joins the server.
        AccessorySlots trinkets = AccessorySlots.registered().stream().filter(slots -> slots.id().equals("trinkets")).findFirst().orElse(null);
        if (trinkets == null || !Services.PLATFORM.getPlatformName().equals("Fabric")) {
            helper.succeed();
            return;
        }
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.getInventory().clearContent();
        check(helper, trinkets.equip(player, new ItemStack(BackpackContent.item(BackpackTier.IRON))), "no slot takes a backpack");
        ItemStack worn = AccessorySlots.onBack(player);
        Backpacks.data(helper.getLevel().getServer(), worn).items().setItem(0, new ItemStack(Items.APPLE));
        helper.runAfterDelay(25, () -> {
            BackpackSummary summary = worn.get(BackpackContent.SUMMARY.get());
            check(helper, summary != null && summary.used() == 1, "the worn backpack isn't ticked: " + summary);
            helper.succeed();
        });
    }

    private static void check(GameTestHelper helper, boolean condition, String message) {
        if (!condition) {
            helper.fail(message);
        }
    }
}
