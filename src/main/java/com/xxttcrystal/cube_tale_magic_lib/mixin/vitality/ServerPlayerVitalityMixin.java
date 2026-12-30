package com.xxttcrystal.cube_tale_magic_lib.mixin.vitality;

import com.xxttcrystal.cube_tale_magic_lib.vitality.VitalityEvents;
import com.xxttcrystal.cube_tale_magic_lib.vitality.VitalityAccess;
import com.xxttcrystal.cube_tale_magic_lib.api.form.PlayerForms;
import com.xxttcrystal.cube_tale_magic_lib.api.attribute.PlayerAttributesLoadedEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ServerPlayer implements death without calling LivingEntity.die. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerVitalityMixin implements VitalityAccess {
    @Shadow private int spawnInvulnerableTime;

    @Override public boolean ctml$hasSpawnProtection() { return spawnInvulnerableTime > 0; }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void ctml$invulnerable(DamageSource source, float amount, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> result) {
        if (((ServerPlayer)(Object)this).hasEffect(com.xxttcrystal.cube_tale_magic_lib.effect.Invulnerability.EFFECT)) result.setReturnValue(false);
    }

    @Inject(method = "restoreFrom", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/world/entity/ai/attributes/AttributeMap;assignBaseValues(Lnet/minecraft/world/entity/ai/attributes/AttributeMap;)V"))
    private void ctml$restorePlayerAttributesBeforeHealth(ServerPlayer original, boolean keepEverything, CallbackInfo callback) {
        NeoForge.EVENT_BUS.post(new PlayerAttributesLoadedEvent((ServerPlayer) (Object) this, original, !keepEverything));
    }

    @Redirect(method = "die", at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/common/CommonHooks;onLivingDeath(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;)Z"))
    private boolean ctml$actualPlayerDeath(LivingEntity entity, DamageSource source) {
        boolean canceled = CommonHooks.onLivingDeath(entity, source);
        if (!canceled) {
            VitalityEvents.clearForDeath(entity, source);
            PlayerForms.clearForDeath((ServerPlayer) entity);
        }
        return canceled;
    }
}
