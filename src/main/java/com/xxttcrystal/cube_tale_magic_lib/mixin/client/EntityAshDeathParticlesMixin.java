package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.xxttcrystal.cube_tale_magic_lib.client.effect.DeathPresentation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep ordinary death processing and sound; replace only the terminal white poof with ash. */
@Mixin(LivingEntity.class)
public abstract class EntityAshDeathParticlesMixin {
    @Inject(method = "handleEntityEvent", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$ashPoof(byte event, CallbackInfo ci) {
        if (event == 60 && DeathPresentation.hidden((Entity) (Object) this)) ci.cancel();
    }
}
