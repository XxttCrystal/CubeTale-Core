package com.xxttcrystal.cube_tale_magic_lib.smoke;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Smoke-only screen: the real item tooltips of several stacks laid out in a grid for one screenshot. */
final class RarityPreviewScreen extends Screen {
    private final List<ItemStack> stacks;

    RarityPreviewScreen(List<ItemStack> stacks) {
        super(Component.literal("rarity preview"));
        this.stacks = stacks;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int columns = 3, rows = (stacks.size() + columns - 1) / columns;
        int cellWidth = width / columns, cellHeight = height / Math.max(1, rows);
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack stack = stacks.get(i);
            int x = (i % columns) * cellWidth + 4, y = (i / columns) * cellHeight + 14;
            graphics.renderItem(stack, x, y - 12);
            graphics.renderItemDecorations(font, stack, x, y - 12);
            // Same path as an inventory slot, so tooltip events see the stack.
            graphics.renderTooltip(font, stack, x + 6, y + 8);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
