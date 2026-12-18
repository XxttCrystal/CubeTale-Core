package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.xxttcrystal.cube_tale_magic_lib.client.effect.DeathPresentation;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Also suppress dispatcher-owned shadows/fire/hitboxes, which RenderLivingEvent cannot suppress. */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityAshDispatchMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$ashBody(Entity entity, double x, double y, double z, float yaw, float partial,
                                   PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (DeathPresentation.hidden(entity)) ci.cancel();
    }
}
