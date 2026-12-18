package com.xxttcrystal.cube_tale_magic_lib.mixin.effect;

import com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class StunnedLivingMixin {
    @Inject(method = "isImmobile", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$skipAiAndInput(CallbackInfoReturnable<Boolean> callback) {
        LivingEntity entity = (LivingEntity) (Object) this;
        if (ActionRestrictions.immobilized(entity)) {
            entity.setJumping(false);
            callback.setReturnValue(true);
        }
    }

    @ModifyExpressionValue(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;isControlledByLocalInstance()Z"))
    private boolean cubeMagic$simulateStunnedPlayer(boolean original) {
        // The server owns physical movement while it disregards the player's position packets.
        return original || (Object) this instanceof ServerPlayer player && !player.isPassenger()
                && ActionRestrictions.immobilized(player);
    }

    @Inject(method = "startUsingItem", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$blockItemUse(InteractionHand hand, CallbackInfo callback) {
        if (ActionRestrictions.stunned((LivingEntity) (Object) this)) callback.cancel();
    }

    @Inject(method = "jumpFromGround", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$blockJump(CallbackInfo callback) {
        if (ActionRestrictions.stunned((LivingEntity) (Object) this)) callback.cancel();
    }
}
