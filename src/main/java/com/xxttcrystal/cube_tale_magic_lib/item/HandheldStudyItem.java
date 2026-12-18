package com.xxttcrystal.cube_tale_magic_lib.item;

import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellStudy;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Reusable handheld access to the same spell loadout and study screens as their block forms. */
public final class HandheldStudyItem extends Item {
    public enum Kind { MIRROR, OBSERVATORY }

    private final Kind kind;

    public HandheldStudyItem(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (kind == Kind.OBSERVATORY && player instanceof ServerPlayer server) SpellStudy.sendProgress(server);
        if (level.isClientSide) SpellItemClientHooks.openStudy(kind, hand);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
