package com.nightbeam.omnivault.network.client;

import com.nightbeam.omnivault.client.gui.GuiStyle;
import com.nightbeam.omnivault.client.gui.OVButton;
import com.nightbeam.omnivault.network.menu.BusMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.Locale;

public class BusScreen extends AbstractContainerScreen<BusMenu> {
    public BusScreen(BusMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, BusMenu.playerY(menu.kind()) + 82);
        inventoryLabelY = BusMenu.playerY(menu.kind()) - 11;
    }

    @Override
    protected void init() {
        super.init();
        boolean storage = menu.kind() == BusMenu.Kind.STORAGE;
        if (menu.kind() != BusMenu.Kind.EXPORT && menu.kind() != BusMenu.Kind.CONSTRUCTOR) {
            addRenderableWidget(new OVButton(leftPos + 8, topPos + (storage ? 19 : 22), 18, 18,
                    () -> Component.literal(menu.denyList() ? "✖" : "✔"),
                    () -> Component.translatable(menu.denyList() ? "gui.omnivault.filter.deny" : "gui.omnivault.filter.allow"),
                    () -> click(BusMenu.BUTTON_MODE)));
        }
        if (storage) {
            addRenderableWidget(new OVButton(leftPos + 28, topPos + 19, 18, 18,
                    () -> Component.literal(switch (menu.access()) {
                        case BOTH -> "⇅";
                        case INSERT_ONLY -> "↓";
                        case EXTRACT_ONLY -> "↑";
                    }),
                    () -> Component.translatable("gui.omnivault.access." + menu.access().name().toLowerCase(Locale.ROOT)),
                    () -> click(BusMenu.BUTTON_ACCESS)));
            addRenderableWidget(new OVButton(leftPos + 50, topPos + 28, 12, 12, () -> Component.literal("-"),
                    () -> Component.translatable("gui.omnivault.priority.tooltip"),
                    () -> click(BusMenu.BUTTON_PRIORITY_BASE + (minecraft.hasShiftDown() ? 0 : 1))));
            addRenderableWidget(new OVButton(leftPos + 82, topPos + 28, 12, 12, () -> Component.literal("+"),
                    () -> Component.translatable("gui.omnivault.priority.tooltip"),
                    () -> click(BusMenu.BUTTON_PRIORITY_BASE + (minecraft.hasShiftDown() ? 3 : 2))));
        }
    }

    private void click(int id) {
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        extractTooltip(graphics, mouseX, mouseY);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        GuiStyle.window(graphics, leftPos, topPos, imageWidth, imageHeight);
        GuiStyle.playerInventory(graphics, leftPos + 8, topPos + BusMenu.playerY(menu.kind()));
        if (menu.kind() == BusMenu.Kind.STORAGE) {
            // Rows a Filter Upgrade would unlock stay an empty well.
            int rows = menu.maxFilterSlots() / 9;
            GuiStyle.slots(graphics, leftPos + BusMenu.STORAGE_UPGRADE_X - 1, topPos + BusMenu.STORAGE_UPGRADE_Y - 1, 4, 1);
            GuiStyle.well(graphics, leftPos + BusMenu.STORAGE_FILTER_X - 2, topPos + BusMenu.STORAGE_FILTER_Y - 2, 9 * 18 + 2, rows * 18 + 2);
            GuiStyle.slots(graphics, leftPos + BusMenu.STORAGE_FILTER_X - 1, topPos + BusMenu.STORAGE_FILTER_Y - 1, 9, menu.filterSlots() / 9);
            return;
        }
        GuiStyle.panel(graphics, leftPos + BusMenu.FILTER_X - 5, topPos + BusMenu.FILTER_Y - 5, 62, 62);
        GuiStyle.slots(graphics, leftPos + BusMenu.FILTER_X - 1, topPos + BusMenu.FILTER_Y - 1, 3, 3);
        GuiStyle.panel(graphics, leftPos + BusMenu.UPGRADE_X - 5, topPos + 4, 26, 80);
        GuiStyle.slots(graphics, leftPos + BusMenu.UPGRADE_X - 1, topPos + 7, 1, 4);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        GuiStyle.title(graphics, font, title, 8, 6);
        GuiStyle.labelDim(graphics, font, playerInventoryTitle, 8, inventoryLabelY);
        if (menu.kind() == BusMenu.Kind.STORAGE) {
            GuiStyle.labelDim(graphics, font, Component.translatable("gui.omnivault.priority"), 50, 18);
            GuiStyle.centered(graphics, font, Component.literal(String.valueOf(menu.priority())), 72, 30, GuiStyle.TEXT);
            int locked = menu.filterSlots() / 9;
            if (locked < menu.maxFilterSlots() / 9) {
                GuiStyle.centered(graphics, font, Component.translatable("gui.omnivault.filter.more"), 88,
                        BusMenu.STORAGE_FILTER_Y + locked * 18 + 4, GuiStyle.TEXT_DIM);
            }
        }
    }
}
