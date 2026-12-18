package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.xxttcrystal.cube_tale_magic_lib.api.weapon.SpearItem;
import com.xxttcrystal.cube_tale_magic_lib.client.SpearAnimation;
import com.xxttcrystal.cube_tale_magic_lib.client.SpearPoses;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
abstract class SpearArmMixin {
    @Unique private float cubeMagic$partial;
    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("HEAD"))
    private void cubeMagic$captureTime(LivingEntity owner,float walk,float amount,float age,float yaw,float pitch,CallbackInfo callback) {
        cubeMagic$partial=age-owner.tickCount;
    }
    @Inject(method="poseRightArm",at=@At("HEAD"),cancellable=true)
    private void cubeMagic$rightArm(LivingEntity owner,CallbackInfo callback) {
        if(SpearPoses.poseArm((HumanoidModel<?>)(Object)this,owner,HumanoidArm.RIGHT,cubeMagic$partial)) callback.cancel();
    }
    @Inject(method="poseLeftArm",at=@At("HEAD"),cancellable=true)
    private void cubeMagic$leftArm(LivingEntity owner,CallbackInfo callback) {
        if(SpearPoses.poseArm((HumanoidModel<?>)(Object)this,owner,HumanoidArm.LEFT,cubeMagic$partial)) callback.cancel();
    }
    @ModifyExpressionValue(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At(value="FIELD",target="Lnet/minecraft/client/model/HumanoidModel;swimAmount:F",ordinal=4))
    private float cubeMagic$rightSwim(float amount,LivingEntity owner) {
        return owner.getItemInHand(owner.getMainArm()==HumanoidArm.RIGHT?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND).getItem() instanceof SpearItem ? 0 : amount;
    }
    @ModifyExpressionValue(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At(value="FIELD",target="Lnet/minecraft/client/model/HumanoidModel;swimAmount:F",ordinal=5))
    private float cubeMagic$leftSwim(float amount,LivingEntity owner) {
        return owner.getItemInHand(owner.getMainArm()==HumanoidArm.LEFT?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND).getItem() instanceof SpearItem ? 0 : amount;
    }
    @Inject(method="setupAttackAnimation",at=@At("HEAD"),cancellable=true)
    private void cubeMagic$stab(LivingEntity owner,float age,CallbackInfo callback) {
        var model=(HumanoidModel<?>)(Object)this;
        if(model.attackTime>0 && owner.getMainHandItem().getItem() instanceof SpearItem) {
            SpearAnimation.thirdAttackArm(model,owner.swingingArm==InteractionHand.OFF_HAND?owner.getMainArm().getOpposite():owner.getMainArm(),model.attackTime);
            callback.cancel();
        }
    }
}
