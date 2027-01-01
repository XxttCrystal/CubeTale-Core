package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import com.xxttcrystal.cube_tale_magic_lib.combat.CombatPipeline;
import com.xxttcrystal.cube_tale_magic_lib.item.WovenArmor;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(LivingEntity.class)
public abstract class CombatDamageMixin {
    @Inject(method = "hurt", at = @At("HEAD"))
    private void cubeMagic$beginDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        CombatPipeline.begin((LivingEntity)(Object)this, source);
    }

    @Inject(method = "hurt", at = @At("RETURN"))
    private void cubeMagic$endDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        CombatPipeline.end((LivingEntity)(Object)this, source);
    }

    @ModifyArgs(method = "getDamageAfterArmorAbsorb", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/damagesource/CombatRules;getDamageAfterAbsorb(Lnet/minecraft/world/entity/LivingEntity;FLnet/minecraft/world/damagesource/DamageSource;FF)F"))
    private void cubeMagic$armorPenetration(Args args) {
        LivingEntity target = args.get(0);
        DamageSource source = args.get(2);
        float armor = WovenArmor.armorForHit(target, args.get(3));
        args.set(3, CombatPipeline.effectiveArmor(target, source, armor, false));
        args.set(4, CombatPipeline.effectiveArmor(target, source, args.get(4), true));
    }
}
