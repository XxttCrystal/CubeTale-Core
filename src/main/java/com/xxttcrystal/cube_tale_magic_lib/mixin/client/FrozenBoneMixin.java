package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.xxttcrystal.cube_tale_magic_lib.client.effect.FrozenPose;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelPart.class)
abstract class FrozenBoneMixin {
    @Shadow @Final private List<ModelPart.Cube> cubes;

    @Inject(method = "translateAndRotate", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$holdBone(PoseStack pose, CallbackInfo callback) {
        if (FrozenPose.applyBone((ModelPart)(Object)this, cubes, pose)) callback.cancel();
    }
}
