package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.xxttcrystal.cube_tale_magic_lib.client.SpearPoses;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
abstract class SpearHeldLayerMixin {
    @Unique private float cubeMagic$partial;
    @Inject(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",at=@At("HEAD"))
    private void cubeMagic$time(PoseStack pose,MultiBufferSource buffers,int light,LivingEntity owner,float walk,float amount,float partial,float age,float yaw,float pitch,CallbackInfo callback) {
        cubeMagic$partial=partial;
    }
    @Inject(method="renderArmWithItem",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void cubeMagic$poseItem(LivingEntity owner,ItemStack stack,ItemDisplayContext display,HumanoidArm side,PoseStack pose,MultiBufferSource buffers,int light,CallbackInfo callback) {
        SpearPoses.heldItem(pose,owner,side,stack,cubeMagic$partial);
    }
}
