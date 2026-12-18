package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import com.xxttcrystal.cube_tale_magic_lib.api.combat.CombatActions;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.animal.IronGolem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** These vanilla melee implementations replace rather than delegate to Mob.doHurtTarget. */
@Mixin({Bee.class, IronGolem.class})
public abstract class SpecialMobAttackMixin {
    @Redirect(method = "doHurtTarget", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean cubeMagic$specialMelee(Entity target, DamageSource source, float damage) {
        return CombatActions.hurt(target, source, damage);
    }
}
