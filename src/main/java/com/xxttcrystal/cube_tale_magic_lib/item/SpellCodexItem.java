package com.xxttcrystal.cube_tale_magic_lib.item;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** Spell codex: one per registered spell. Right-click opens the two-page codex screen on the client. */
public class SpellCodexItem extends Item {
    public SpellCodexItem(Properties properties) { super(properties); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        var spell = ModItems.spellOf(stack);
        if (spell.isEmpty()) return InteractionResultHolder.fail(stack);
        // An unlearned book cannot be opened (creative players know every spell).
        if (!com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.knows(player, spell.get().value())) {
            if (level.isClientSide) player.displayClientMessage(Component.translatable("spell.cube_tale_magic_lib.unreadable")
                    .withStyle(ChatFormatting.RED), true);
            return InteractionResultHolder.fail(stack);
        }
        if (player instanceof net.minecraft.server.level.ServerPlayer server) {
            if (com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.get(player).learned().contains(spell.get().key().location())
                    && com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.learn(server, spell.get().key().location(),
                    ModItems.spellLevel(stack), com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.LearnSource.BOOK))
                player.displayClientMessage(Component.translatable("spell.cube_tale_magic_lib.study.upgraded",
                        spell.get().value().displayName()).withStyle(ChatFormatting.LIGHT_PURPLE), true);
            SpellBookEditing.open(server, hand, stack);
        }
        if (level.isClientSide) SpellItemClientHooks.openCodex(spell.get(), hand, stack);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public Component getName(ItemStack stack) {
        return ModItems.spellOf(stack)
                .<Component>map(spell -> Component.translatable("item.cube_tale_magic_lib.spell_codex.named",
                        spell.value().displayName()).withStyle(spell.value().properties().rarity().style()))
                .orElseGet(() -> super.getName(stack));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        ModItems.spellOf(stack).ifPresentOrElse(spell -> {
            Spell value = spell.value();
            SpellText.Scale scale = SpellItemClientHooks.viewerScale();
            SpellItemTooltips.common(value, scale, ModItems.spellLevel(stack), tooltip);
            SpellItemTooltips.description(value, scale, ModItems.spellLevel(stack)).ifPresent(d -> tooltip.add(d.withStyle(ChatFormatting.GRAY)));
            tooltip.add(Component.translatable("spell.cube_tale_magic_lib.tooltip.cost_cooldown",
                    SpellText.mana(value, scale, ModItems.spellLevel(stack)), SpellText.cooldown(value, scale)).withStyle(SpellItemTooltips.STAT));
            if (!scale.isIdentity())
                tooltip.add(Component.translatable("spell.cube_tale_magic_lib.tooltip.scaled").withStyle(ChatFormatting.DARK_GRAY));
            tooltip.add(Component.translatable("item.cube_tale_magic_lib.spell_codex.usage").withStyle(ChatFormatting.GRAY));
        }, () -> tooltip.add(Component.translatable("spell.cube_tale_magic_lib.tooltip.unknown").withStyle(ChatFormatting.RED)));
    }
}
