package com.xxttcrystal.cube_tale_magic_lib.compat.jei;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;

/** A client display, not a server crafting recipe. Its contents follow the current study data. */
public record SpellDisplay(Holder<Spell> spell) {
    public ItemStack book(IFocusGroup focuses) {
        return focuses.getItemStackFocuses().map(focus -> focus.getTypedValue().getIngredient())
                .filter(stack -> stack.is(ModItems.SPELL_CODEX.get()))
                .filter(stack -> ModItems.spellOf(stack).filter(holder -> holder.is(spell.unwrapKey().orElseThrow())).isPresent())
                .findFirst().map(stack -> ModItems.codex(spell, ModItems.spellLevel(stack)))
                .orElseGet(() -> ModItems.codex(spell, spell.value().properties().maxLevel()));
    }
}
