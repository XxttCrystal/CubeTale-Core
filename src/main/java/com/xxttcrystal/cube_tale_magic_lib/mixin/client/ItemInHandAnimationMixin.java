package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.xxttcrystal.cube_tale_magic_lib.client.animation.ClientAnimations;
import com.xxttcrystal.cube_tale_magic_lib.client.effect.FrozenPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** First-person hand tracks: an extra transform around each hand, empty or holding an item. */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandAnimationMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"))
    private void cubeMagic$pushHand(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand,
                                    float swing, ItemStack stack, float equip, PoseStack pose, MultiBufferSource buffers,
                                    int light, CallbackInfo ci) {
        pose.pushPose();
        if (!FrozenPose.frozen(player)) ClientAnimations.transformHand(pose, player, hand, partialTick);
    }

    @Inject(method = "renderArmWithItem", at = @At("TAIL"))
    private void cubeMagic$popHand(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand,
                                   float swing, ItemStack stack, float equip, PoseStack pose, MultiBufferSource buffers,
                                   int light, CallbackInfo ci) {
        pose.popPose();
    }
}
