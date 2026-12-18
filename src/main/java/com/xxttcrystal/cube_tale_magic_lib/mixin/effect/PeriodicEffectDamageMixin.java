package com.xxttcrystal.cube_tale_magic_lib.mixin.effect;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.PeriodicDamage;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MobEffectInstance.class)
abstract class PeriodicEffectDamageMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/effect/MobEffect;applyEffectTick(Lnet/minecraft/world/entity/LivingEntity;I)Z"))
    private boolean cubeMagic$periodicDamage(MobEffect effect, LivingEntity target, int amplifier, Operation<Boolean> original) {
        try (var scope = PeriodicDamage.beginEffectTick(target)) {
            return original.call(effect, target, amplifier);
        }
    }
}
