package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import com.xxttcrystal.cube_tale_magic_lib.api.combat.CombatActions;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.hoglin.HoglinBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(HoglinBase.class)
public interface HoglinAttackMixin {
    @Redirect(method = "hurtAndThrowTarget", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private static boolean cubeMagic$hoglinMelee(LivingEntity target, DamageSource source, float damage) {
        return CombatActions.hurt(target, source, damage);
    }
}
