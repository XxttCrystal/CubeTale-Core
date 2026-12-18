package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.xxttcrystal.cube_tale_magic_lib.damage.DamageTransforms;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(LivingEntity.class)
public abstract class LivingDamageTransformMixin {
    @WrapMethod(method = "hurt")
    private boolean cubeMagic$transformDamage(DamageSource source, float amount, Operation<Boolean> original) {
        LivingEntity target = (LivingEntity)(Object)this;
        // Player.hurt transforms before its own immunity checks and difficulty scaling.
        return target instanceof Player ? original.call(source, amount)
                : DamageTransforms.hurt(target, source, amount, original);
    }
}
