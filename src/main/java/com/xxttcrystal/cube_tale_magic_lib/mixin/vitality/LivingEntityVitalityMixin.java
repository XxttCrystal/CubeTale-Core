package com.xxttcrystal.cube_tale_magic_lib.mixin.vitality;

import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import com.xxttcrystal.cube_tale_magic_lib.api.attribute.PlayerAttributesLoadedEvent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import com.xxttcrystal.cube_tale_magic_lib.vitality.VitalityAccess;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.EventHooks;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityVitalityMixin implements VitalityAccess {
    @Shadow @Final private static EntityDataAccessor<Float> DATA_HEALTH_ID;
    @Shadow protected boolean dead;
    @Shadow private DamageSource lastDamageSource;
    @Shadow private long lastDamageStamp;
    @Shadow protected Player lastHurtByPlayer;
    @Shadow protected int lastHurtByPlayerTime;
    @Shadow protected abstract void internalSetAbsorptionAmount(float amount);
    @Unique private boolean ctml$loadingVitality;

    @Override public void ctml$setRawHealth(float health) {
        ((LivingEntity) (Object) this).getEntityData().set(DATA_HEALTH_ID, health);
    }

    @Override public void ctml$setRawAbsorption(float absorption) {
        this.internalSetAbsorptionAmount(absorption);
    }

    @Invoker("checkTotemDeathProtection")
    public abstract boolean ctml$tryTotem(DamageSource source);

    @Override public boolean ctml$isActuallyDead() { return this.dead; }

    /** Keep vanilla death messages, kill credit and player loot without broadcasting a hit. */
    @Override public void ctml$recordHealthLoss(DamageSource source) {
        LivingEntity target = (LivingEntity) (Object) this;
        lastDamageSource = source;
        lastDamageStamp = target.level().getGameTime();
        if (source.getEntity() instanceof LivingEntity attacker) {
            target.setLastHurtByMob(attacker);
            if (attacker instanceof TamableAnimal pet && pet.isTame() && pet.getOwner() instanceof Player owner) {
                attacker = owner;
            }
            if (attacker instanceof Player player) {
                lastHurtByPlayer = player;
                lastHurtByPlayerTime = 100;
            }
        }
    }

    @Inject(method = "setHealth", at = @At("HEAD"), cancellable = true)
    private void ctml$directHealth(float health, CallbackInfo ci) {
        if (!ctml$loadingVitality && Vitality.applyDirectHealth((LivingEntity) (Object) this, health)) ci.cancel();
    }

    @Inject(method = "readAdditionalSaveData", at = @At("HEAD"))
    private void ctml$beginLoad(CompoundTag tag, CallbackInfo ci) { ctml$loadingVitality = true; }

    @Inject(method = "readAdditionalSaveData", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"))
    private void ctml$restorePlayerAttributesBeforeHealth(CompoundTag tag, CallbackInfo callback) {
        if ((Object) this instanceof ServerPlayer player) NeoForge.EVENT_BUS.post(new PlayerAttributesLoadedEvent(player));
    }

    @Inject(method = "readAdditionalSaveData", at = @At("RETURN"))
    private void ctml$finishLoad(CompoundTag tag, CallbackInfo ci) { ctml$loadingVitality = false; }

    @Inject(method = "isAlive", at = @At("HEAD"), cancellable = true)
    private void ctml$criticalAlive(CallbackInfoReturnable<Boolean> cir) {
        LivingEntity entity = (LivingEntity) (Object) this;
        if (!entity.isRemoved() && Vitality.isCritical(entity)) cir.setReturnValue(true);
    }

    @Inject(method = "isDeadOrDying", at = @At("HEAD"), cancellable = true)
    private void ctml$criticalNotDying(CallbackInfoReturnable<Boolean> cir) {
        if (Vitality.isCritical((LivingEntity) (Object) this)) cir.setReturnValue(false);
    }

    @Redirect(method = "heal", at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/event/EventHooks;onLivingHeal(Lnet/minecraft/world/entity/LivingEntity;F)F"))
    private float ctml$healing(LivingEntity entity, float amount) {
        float eventAmount = EventHooks.onLivingHeal(entity, amount);
        Vitality.applyHealing(entity, eventAmount);
        return 0; // The actual heal, including overflow and reserve repayment, was performed once above.
    }

    @Redirect(method = "actuallyHurt", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"))
    private void ctml$damageHealth(LivingEntity entity, float health, DamageSource source, float amount) {
        Vitality.applyDamageHealth(entity, health, source);
    }

    @Inject(method = "setAbsorptionAmount", at = @At("HEAD"), cancellable = true)
    private void ctml$absorption(float amount, CallbackInfo ci) {
        Vitality.setAbsorption((LivingEntity) (Object) this, amount);
        ci.cancel();
    }

    @Inject(method = "getMaxAbsorption", at = @At("RETURN"), cancellable = true)
    private void ctml$localAbsorptionCap(CallbackInfoReturnable<Float> cir) {
        double owned = Vitality.state((LivingEntity) (Object) this).absorption();
        cir.setReturnValue((float) Math.min(Float.MAX_VALUE, cir.getReturnValueF() + owned));
    }

    @Inject(method = "onAttributeUpdated", at = @At("HEAD"), cancellable = true)
    private void ctml$preserveOverheal(Holder<Attribute> attribute, CallbackInfo ci) {
        if (attribute.is(Attributes.MAX_ABSORPTION)) {
            Vitality.absorptionAttributeChanged((LivingEntity) (Object) this);
            ci.cancel();
        }
    }

    @Redirect(method = "die", at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/common/CommonHooks;onLivingDeath(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;)Z"))
    private boolean ctml$actualDeath(LivingEntity entity, DamageSource source) {
        boolean canceled = CommonHooks.onLivingDeath(entity, source);
        if (!canceled) com.xxttcrystal.cube_tale_magic_lib.vitality.VitalityEvents.clearForDeath(entity, source);
        return canceled;
    }
}
