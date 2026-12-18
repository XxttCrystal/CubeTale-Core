package com.xxttcrystal.cube_tale_magic_lib.compat.jei;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModBlocks;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.Comparator;
import javax.annotation.Nullable;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Discovered only by JEI on the client; the common mod entry never loads optional JEI classes. */
@JeiPlugin
public final class SpellJeiPlugin implements IModPlugin {
    public static final RecipeType<SpellDisplay> LEARNING = RecipeType.create(CubeTaleMagicLib.MOD_ID, "spell_learning", SpellDisplay.class);
    public static final RecipeType<SpellDisplay> DETAILS = RecipeType.create(CubeTaleMagicLib.MOD_ID, "spell_details", SpellDisplay.class);
    @Nullable private static IJeiRuntime runtime;

    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "spells");
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        var interpreter = new SpellSubtype();
        registration.registerSubtypeInterpreter(ModItems.SPELL_CODEX.get(), interpreter);
        registration.registerSubtypeInterpreter(ModItems.SPELL_CORE.get(), interpreter);
        registration.registerSubtypeInterpreter(ModItems.ENCHANTED_SPELL_CORE.get(), interpreter);
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var gui = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(new SpellCategory(gui, true), new SpellCategory(gui, false));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        var displays = Spells.REGISTRY.holders().filter(holder -> !holder.value().characterSkill()).sorted(Comparator.comparing(holder -> holder.key().location().toString()))
                .map(SpellDisplay::new).toList();
        registration.addRecipes(LEARNING, displays);
        registration.addRecipes(DETAILS, displays);
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalysts(LEARNING, ModBlocks.OBSERVATORY.get(), ModBlocks.GOLDEN_LECTERN.get());
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime available) { runtime = available; }

    @Override
    public void onRuntimeUnavailable() { runtime = null; }

    @Nullable
    public static IJeiRuntime runtime() { return runtime; }

    /** Ingredient identity includes the level; recipe lookups group every level of the same spell. */
    public static final class SpellSubtype implements ISubtypeInterpreter<ItemStack> {
        private record Leveled(ResourceLocation spell, int level) {}

        @Override
        @Nullable
        public Object getSubtypeData(ItemStack stack, UidContext context) {
            ResourceLocation spell = stack.get(ModItems.SPELL.get());
            return spell == null ? null : context == UidContext.Recipe ? spell : new Leveled(spell, ModItems.spellLevel(stack));
        }

        @Override
        public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) { return ""; }
    }
}
