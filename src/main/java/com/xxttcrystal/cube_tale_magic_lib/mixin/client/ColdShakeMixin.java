package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.xxttcrystal.cube_tale_magic_lib.client.effect.FrozenPose;
import com.xxttcrystal.cube_tale_magic_lib.effect.ColdEffects;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntityRenderer.class)
abstract class ColdShakeMixin {
    @WrapMethod(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V")
    private void cubeMagic$freezeModel(LivingEntity actor, float yaw, float partial, PoseStack pose,
                                       MultiBufferSource buffers, int light, Operation<Void> original) {
        FrozenPose.render(actor, () -> original.call(actor, yaw, partial, pose, buffers, light));
    }

    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;setupRotations(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V"))
    private void cubeMagic$holdFacing(LivingEntityRenderer<?, ?> renderer, LivingEntity actor, PoseStack pose,
                                      float age, float yaw, float partial, float size, Operation<Void> original) {
        FrozenPose.transform(pose, true, local -> original.call(renderer, actor, local, age, yaw, partial, size));
    }

    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;scale(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;F)V"))
    private void cubeMagic$holdScale(LivingEntityRenderer<?, ?> renderer, LivingEntity actor, PoseStack pose,
                                     float partial, Operation<Void> original) {
        FrozenPose.transform(pose, false, local -> original.call(renderer, actor, local, partial));
    }

    @ModifyReturnValue(method = "getOverlayCoords", at = @At("RETURN"))
    private static int cubeMagic$noFrozenFlash(int vanilla, LivingEntity entity, float white) {
        return FrozenPose.frozen(entity) ? OverlayTexture.NO_OVERLAY : vanilla;
    }

    @ModifyReturnValue(method = "isShaking", at = @At("RETURN"))
    private boolean cubeMagic$shiver(boolean vanilla, LivingEntity entity) {
        return !FrozenPose.frozen(entity)
                && (vanilla || entity instanceof Player && ColdEffects.visible(entity, ColdEffects.CHILL.getId()));
    }
}
