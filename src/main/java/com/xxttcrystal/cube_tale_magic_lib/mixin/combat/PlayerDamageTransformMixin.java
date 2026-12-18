package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.xxttcrystal.cube_tale_magic_lib.damage.DamageTransforms;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Player.class)
public abstract class PlayerDamageTransformMixin {
    @WrapMethod(method = "hurt")
    private boolean cubeMagic$transformDamage(DamageSource source, float amount, Operation<Boolean> original) {
        return DamageTransforms.hurt((LivingEntity)(Object)this, source, amount, original);
    }
}
