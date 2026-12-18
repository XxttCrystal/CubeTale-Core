package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import net.minecraft.client.model.AbstractZombieModel;
import net.minecraft.client.model.AnimationUtils;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.TridentItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractZombieModel.class)
public abstract class ZombieRangedPoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/monster/Monster;FFFFF)V", at = @At("TAIL"))
    private void cubeMagic$rangedPose(Monster mob, float limbSwing, float limbSwingAmount, float ageInTicks,
                                     float headYaw, float headPitch, CallbackInfo callback) {
        HumanoidModel<?> model = (HumanoidModel<?>) (Object) this;
        if (mob.isUsingItem()) {
            var item = mob.getUseItem().getItem();
            boolean right = rightArm(mob, mob.getUsedItemHand());
            if (item instanceof BowItem) {
                model.rightArm.yRot = model.head.yRot - (right ? 0.1F : 0.5F);
                model.leftArm.yRot = model.head.yRot + (right ? 0.5F : 0.1F);
                model.rightArm.xRot = model.leftArm.xRot = model.head.xRot - (float) Math.PI / 2;
            } else if (item instanceof CrossbowItem) {
                AnimationUtils.animateCrossbowCharge(model.rightArm, model.leftArm, mob, right);
            } else if (item instanceof TridentItem && !(mob instanceof Drowned)) {
                var arm = right ? model.rightArm : model.leftArm;
                arm.xRot = model.head.xRot - 2.8F;
                arm.yRot = model.head.yRot;
            }
        } else {
            for (var hand : InteractionHand.values()) {
                if (!CrossbowItem.isCharged(mob.getItemInHand(hand))) continue;
                AnimationUtils.animateCrossbowHold(model.rightArm, model.leftArm, model.head, rightArm(mob, hand));
                break;
            }
        }
    }

    private static boolean rightArm(Monster mob, InteractionHand hand) {
        return (mob.getMainArm() == HumanoidArm.RIGHT) == (hand == InteractionHand.MAIN_HAND);
    }
}
