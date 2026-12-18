package com.xxttcrystal.cube_tale_magic_lib.compat.jei;

import com.xxttcrystal.cube_tale_magic_lib.client.codex.SpellCodexPage;
import com.xxttcrystal.cube_tale_magic_lib.client.learning.SpellLearningPage;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModBlocks;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.inputs.IJeiInputHandler;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.gui.widgets.IRecipeWidget;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Two searchable displays: book sources teach learning methods, book uses show the shared codex. */
public final class SpellCategory implements IRecipeCategory<SpellDisplay> {
    // JEI caches recipe dimensions across screen resizes. Keep every layout the same size, fitting its
    // minimum 175px recipe GUI: 135px remain below the paged navigation. The pages draw their own border.
    private static final float PAGE_SCALE = 0.75f;
    private final boolean learning;
    private final IDrawable icon;

    public SpellCategory(IGuiHelper gui, boolean learning) {
        this.learning = learning;
        icon = gui.createDrawableItemLike(learning ? ModBlocks.OBSERVATORY.get() : ModItems.SPELL_CODEX.get());
    }

    @Override
    public RecipeType<SpellDisplay> getRecipeType() { return learning ? SpellJeiPlugin.LEARNING : SpellJeiPlugin.DETAILS; }

    @Override
    public Component getTitle() {
        return Component.translatable("spell.cube_tale_magic_lib.jei." + (learning ? "learning" : "details"));
    }

    @Override public IDrawable getIcon() { return icon; }
    @Override public int getWidth() { return (int) Math.ceil(256 * PAGE_SCALE); }
    @Override public int getHeight() { return (int) Math.ceil(180 * PAGE_SCALE); }
    @Override public boolean needsRecipeBorder() { return false; }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, SpellDisplay display, IFocusGroup focuses) {
        builder.addInvisibleIngredients(learning ? RecipeIngredientRole.OUTPUT : RecipeIngredientRole.INPUT)
                .addItemStack(display.book(focuses));
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder builder, SpellDisplay display, IFocusGroup focuses) {
        var page = new PageWidget(display, ModItems.spellLevel(display.book(focuses)), learning, PAGE_SCALE);
        builder.addWidget(page);
        builder.addInputHandler(page);
    }

    @Override
    public ResourceLocation getRegistryName(SpellDisplay display) { return display.spell().unwrapKey().orElseThrow().location(); }

    @Override
    public List<ResourceLocation> getSourceRecipeIds(SpellDisplay display) { return List.of(); }

    private static final class PageWidget implements IRecipeWidget, IJeiInputHandler {
        private final SpellLearningPage study;
        private final SpellCodexPage codex;
        private final float scale;

        private PageWidget(SpellDisplay display, int level, boolean learning, float scale) {
            study = learning ? new SpellLearningPage(display.spell()) : null;
            codex = learning ? null : new SpellCodexPage(display.spell(), level);
            this.scale = scale;
        }

        @Override public ScreenPosition getPosition() { return new ScreenPosition(0, 0); }
        @Override public ScreenRectangle getArea() {
            return new ScreenRectangle(0, 0, (int) Math.ceil(256 * scale), (int) Math.ceil(180 * scale));
        }

        @Override
        public void drawWidget(GuiGraphics graphics, double mouseX, double mouseY) {
            graphics.pose().pushPose();
            try {
                graphics.pose().scale(scale, scale, 1);
                if (study != null) study.render(graphics, 0, 0, mouseX / scale, mouseY / scale);
                else codex.render(graphics, 0, 0);
            } finally {
                graphics.pose().popPose();
            }
        }

        @Override
        public boolean handleMouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
            return study != null ? study.mouseScrolled(mouseX / scale, mouseY / scale, scrollY)
                    : codex.mouseScrolled(mouseX / scale, mouseY / scale, scrollY);
        }

        @Override
        public boolean handleInput(double mouseX, double mouseY, IJeiUserInput input) {
            var runtime = SpellJeiPlugin.runtime();
            if (study == null || runtime == null || !input.is(runtime.getKeyMappings().getShowRecipe())) return false;
            var parent = parent(mouseX, mouseY);
            if (parent.isEmpty()) return false;
            if (!input.isSimulate()) {
                ItemStack book = ModItems.codex(parent.get());
                runtime.getRecipesGui().show(runtime.getJeiHelpers().getFocusFactory()
                        .createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, book));
            }
            return true;
        }

        private Optional<Holder.Reference<Spell>> parent(double x, double y) {
            return study == null ? Optional.empty() : study.parentAt(x / scale, y / scale).flatMap(Spells.REGISTRY::getHolder);
        }

        @Override
        public void getTooltip(ITooltipBuilder tooltip, double mouseX, double mouseY) {
            parent(mouseX, mouseY).ifPresent(parent -> {
                tooltip.add(parent.value().displayName());
                tooltip.add(Component.translatable("spell.cube_tale_magic_lib.jei.parent_hint"));
            });
        }
    }
}
