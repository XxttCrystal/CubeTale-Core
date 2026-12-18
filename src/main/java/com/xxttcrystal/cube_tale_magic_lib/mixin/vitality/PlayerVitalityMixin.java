package com.xxttcrystal.cube_tale_magic_lib.mixin.vitality;

import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerVitalityMixin extends LivingEntity {
    protected PlayerVitalityMixin(EntityType<? extends LivingEntity> type, Level level) { super(type, level); }

    @Redirect(method = "actuallyHurt", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;setHealth(F)V"))
    private void ctml$damageHealth(Player entity, float health, DamageSource source, float amount) {
        Vitality.applyDamageHealth(entity, health, source, damageContainers.peek());
    }

    @Inject(method = "isHurt", at = @At("HEAD"), cancellable = true)
    private void ctml$naturalRegeneration(CallbackInfoReturnable<Boolean> cir) {
        if (Vitality.isCritical((Player) (Object) this)) cir.setReturnValue(true);
    }

    @Redirect(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;getHealth()F", ordinal = 1))
    private float ctml$criticalPickup(Player entity) {
        // This single vanilla >0 check gates item/orb pickup. Public health remains exactly zero.
        return Vitality.isCritical(entity) ? 1 : entity.getHealth();
    }
}
