package com.xxttcrystal.cube_tale_magic_lib.debug;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastResult;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

/**
 * Debug carrier for every registered spell and chain. Use: tap to cast; only charged spells need holding and
 * release. Chants and channels continue after a tap. Sneak + use: select the next entry.
 */
public final class DebugWandItem extends Item {
    private static final String KEY = "ctml_debug_entry";

    public DebugWandItem(Properties properties) { super(properties); }

    /** Every spell and chain from the registries, sorted, so real content appears on the wand automatically. */
    record Entry(ResourceLocation id, boolean chain) {}

    static List<Entry> entries() {
        List<Entry> entries = new ArrayList<>();
        Spells.REGISTRY.keySet().stream().filter(Spells::isPublic).sorted(Comparator.comparing(ResourceLocation::toString))
                .forEach(id -> entries.add(new Entry(id, false)));
        Spells.CHAIN_REGISTRY.keySet().stream().sorted(Comparator.comparing(ResourceLocation::toString))
                .forEach(id -> entries.add(new Entry(id, true)));
        return entries;
    }

    static Entry selected(ItemStack stack) {
        List<Entry> entries = entries();
        if (entries.isEmpty()) return null;
        int index = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt(KEY);
        return entries.get(Math.floorMod(index, entries.size()));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(KEY, tag.getInt(KEY) + 1));
                Entry entry = selected(stack);
                if (entry != null) player.displayClientMessage(Component.translatable("item.cube_tale_magic_lib_debug_spells.wand.selected",
                        describe(entry)).withStyle(ChatFormatting.AQUA), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        Entry entry = selected(stack);
        if (entry == null) return InteractionResultHolder.fail(stack);
        boolean hold = !entry.chain() && holds(entry);
        if (!level.isClientSide) {
            CastResult result = entry.chain()
                    ? SpellCaster.castChain(player, Spells.CHAIN_REGISTRY.getHolder(entry.id()).orElseThrow(), CastSource.PLAYER)
                    : SpellCaster.cast(player, Spells.REGISTRY.getHolder(entry.id()).orElseThrow(), CastSource.PLAYER);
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

    private static boolean holds(Entry entry) {
        var spell = Spells.REGISTRY.get(entry.id());
        if (spell == null) return false;
        CastMode mode = spell.properties().mode();
        return mode == CastMode.CHARGE_HOLD;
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
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        Entry entry = selected(stack);
        if (entry != null) tooltip.add(Component.translatable("item.cube_tale_magic_lib_debug_spells.wand.selected", describe(entry))
                .withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("item.cube_tale_magic_lib_debug_spells.wand.usage").withStyle(ChatFormatting.GRAY));
    }

    private static Component describe(Entry entry) {
        if (entry.chain()) return Component.translatable("item.cube_tale_magic_lib_debug_spells.wand.chain", entry.id().toString());
        var spell = Spells.REGISTRY.get(entry.id());
        return spell == null ? Component.literal(entry.id().toString())
                : spell.displayName().copy().append(" (" + spell.properties().mode().name().toLowerCase(java.util.Locale.ROOT) + ")");
    }
}
