package com.nightbeam.omnivault.client.gui;

import com.nightbeam.omnivault.util.RecipeChoices;
import net.minecraft.network.chat.Component;

/** The "2/3" button under a crafting result: shown only when several recipes fit the grid, and switches between them. */
public class RecipeChoiceButton extends OVButton {
    public static final int WIDTH = 26;
    public static final int HEIGHT = 12;

    private final RecipeChoices choices;

    public RecipeChoiceButton(int x, int y, RecipeChoices choices, Runnable action) {
        super(x, y, WIDTH, HEIGHT, () -> Component.literal((choices.index() + 1) + "/" + choices.count()),
                () -> Component.translatable("gui.omnivault.recipe_choice", choices.index() + 1, choices.count()), action);
        this.choices = choices;
        this.visible = false;
    }

    /** Call before each frame's widgets are drawn. */
    public void refresh(boolean gridShown) {
        visible = gridShown && choices.count() > 1;
    }
}
