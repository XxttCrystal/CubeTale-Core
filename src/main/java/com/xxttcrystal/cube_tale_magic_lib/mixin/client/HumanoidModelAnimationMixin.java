package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.xxttcrystal.cube_tale_magic_lib.client.animation.ClientAnimations;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies library animations after vanilla posing; player layers copy these parts in PlayerModel afterwards. */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelAnimationMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void cubeMagic$animate(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                                   float netHeadYaw, float headPitch, CallbackInfo ci) {

        ClientAnimations.pose((HumanoidModel<?>) (Object) this, entity, ageInTicks, netHeadYaw, headPitch);
    }
}
