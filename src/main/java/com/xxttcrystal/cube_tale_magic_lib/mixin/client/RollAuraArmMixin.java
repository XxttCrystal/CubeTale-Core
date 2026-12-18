package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.xxttcrystal.cube_tale_magic_lib.client.effect.RollAuraLayer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerRenderer.class)
abstract class RollAuraArmMixin {
    @Inject(method = "renderHand", at = @At("TAIL"))
    private void cubeMagic$renderRollAura(PoseStack pose, MultiBufferSource buffers, int light,
                                        AbstractClientPlayer player, ModelPart arm, ModelPart sleeve,
                                        CallbackInfo callback) {
        com.xxttcrystal.cube_tale_magic_lib.client.effect.ColdLayer.arm(pose, buffers, player, arm, sleeve, light);
        RollAuraLayer.renderArm(pose, buffers, player, arm, sleeve);
    }
}
