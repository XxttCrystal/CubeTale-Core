package com.xxttcrystal.cube_tale_magic_lib.item;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastResult;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCastContext;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.event.SpellEvent;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Spell core (法术晶核): a one-off spell item, like an Iron's Spells scroll. Use casts the carried spell through the full
 * pipeline (chant, charge and channel included); only charge spells need holding. Chants and channels run after a tap.
 * The core is used up only once the spell took effect at least once; interrupted or cancelled casts keep it. No cooldown, no spell
 * slot. Ordinary cores spend mana; enchanted cores do not and show the enchantment glint.
 */
public class SpellCoreItem extends Item {
    /** Casts started by a core, mapped to the hand holding it; weak so ended contexts are collected. */
    private static final Map<SpellCastContext, InteractionHand> CORE_CASTS = new WeakHashMap<>();
    /** Hand of the core use currently calling into the pipeline (server thread only). */
    private static InteractionHand pendingHand;

    private final boolean enchanted;

    public SpellCoreItem(Properties properties, boolean enchanted) {
        super(properties);
        this.enchanted = enchanted;
    }

    public boolean enchanted() { return enchanted; }

    public CastSource source() { return enchanted ? CastSource.ENCHANTED_CORE : CastSource.CORE; }

    public static void registerEvents() {
        NeoForge.EVENT_BUS.addListener((SpellEvent.PreCast event) -> {
            if (pendingHand != null && isCoreSource(event.context().source())) CORE_CASTS.put(event.context(), pendingHand);
        });
        NeoForge.EVENT_BUS.addListener((SpellEvent.End event) -> {
            InteractionHand hand = CORE_CASTS.remove(event.context());
            if (hand != null && event.context().resolveCount() > 0) consume(event.context(), hand);
        });
    }

    private static boolean isCoreSource(CastSource source) {
        return source == CastSource.CORE || source == CastSource.ENCHANTED_CORE;
    }

    private static void consume(SpellCastContext context, InteractionHand hand) {
        if (!(context.caster() instanceof Player player)) return;
        // An enchanted core that took effect teaches its spell (user 2026-10-23); also in creative.
        if (context.source() == CastSource.ENCHANTED_CORE && player instanceof net.minecraft.server.level.ServerPlayer server
                && context.spell().id() != null)
            com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.learn(server, context.spell().id(), context.spellLevel(),
                    com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.LearnSource.ENCHANTED_CORE);
        if (player.getAbilities().instabuild) return;
        ItemStack stack = player.getItemInHand(hand);
        boolean matches = stack.getItem() instanceof SpellCoreItem core && core.source() == context.source()
                && ModItems.spellOf(stack).filter(h -> h.value() == context.spell()).isPresent()
                && ModItems.spellLevel(stack) == context.spellLevel();
        if (matches) stack.shrink(1);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        var spell = ModItems.spellOf(stack);
        if (spell.isEmpty()) return InteractionResultHolder.fail(stack);
        CastMode mode = spell.get().value().properties().mode();
        boolean hold = mode == CastMode.CHARGE_HOLD;
        if (!level.isClientSide) {
            CastResult result;
            pendingHand = hand;
            try {
                result = SpellCaster.cast(player, spell.get(), source(), ModItems.spellLevel(stack));
            } finally {
                pendingHand = null;
            }
            if (!result.succeeded()) {
                player.displayClientMessage(result.message().copy().withStyle(ChatFormatting.RED), true);
                return InteractionResultHolder.fail(stack);
            }
        }
        if (hold) {
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int remaining) {
        if (!level.isClientSide) SpellCaster.activeCast(entity)
                .filter(context -> context.properties().mode() == CastMode.CHARGE_HOLD)
                .ifPresent(context -> SpellCaster.release(entity, context.castId()));
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) { return 72000; }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BOW; }

    @Override
    public boolean isFoil(ItemStack stack) { return enchanted || super.isFoil(stack); }

    @Override
    public Component getName(ItemStack stack) {
        String key = enchanted ? "item.cube_tale_magic_lib.enchanted_spell_core.named" : "item.cube_tale_magic_lib.spell_core.named";
        return ModItems.spellOf(stack)
                .<Component>map(spell -> Component.translatable(key, spell.value().displayName())
                        .withStyle(spell.value().properties().rarity().style()))
                .orElseGet(() -> super.getName(stack));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        ModItems.spellOf(stack).ifPresentOrElse(holder -> {
            Spell spell = holder.value();
            SpellText.Scale scale = SpellItemClientHooks.viewerScale();
            SpellItemTooltips.common(spell, scale, ModItems.spellLevel(stack), tooltip);
            SpellItemTooltips.description(spell, scale, ModItems.spellLevel(stack)).ifPresent(d -> tooltip.add(d.withStyle(ChatFormatting.GRAY)));
            Component mana = enchanted ? Component.translatable("spell.cube_tale_magic_lib.tooltip.no_mana")
                    : Component.translatable("spell.cube_tale_magic_lib.tooltip.mana", SpellText.mana(spell, scale, ModItems.spellLevel(stack)));
            tooltip.add(Component.translatable("spell.cube_tale_magic_lib.tooltip.core_cost", mana).withStyle(SpellItemTooltips.STAT));
            tooltip.add(Component.translatable("item.cube_tale_magic_lib.spell_core.usage").withStyle(ChatFormatting.GRAY));
        }, () -> tooltip.add(Component.translatable("spell.cube_tale_magic_lib.tooltip.unknown").withStyle(ChatFormatting.RED)));
    }
}
