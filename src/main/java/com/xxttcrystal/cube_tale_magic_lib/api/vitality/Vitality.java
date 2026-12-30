package com.xxttcrystal.cube_tale_magic_lib.api.vitality;

import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageClassification;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.vitality.VitalityAccess;
import com.xxttcrystal.cube_tale_magic_lib.vitality.VitalityAttachments;
import com.xxttcrystal.cube_tale_magic_lib.vitality.VitalityState;
import com.xxttcrystal.cube_tale_magic_lib.vitality.VitalityRecoveryPayload;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import org.jetbrains.annotations.Nullable;

/** Public logical-health queries. Use healFrom for sourced heals and LivingEntity.heal for anonymous recovery. */
public final class Vitality {
    private Vitality() {}

    public static VitalityState state(LivingEntity entity) {
        VitalityState existing = entity.getExistingDataOrNull(VitalityAttachments.STATE);
        return existing == null ? VitalityState.EMPTY : existing;
    }

    public static boolean isCritical(LivingEntity entity) {
        return state(entity).critical() && !((VitalityAccess) entity).ctml$isActuallyDead();
    }

    /** Ordinary positive health, or zero/negative health while the critical reserve sustains life. */
    public static double getLogicalHealth(LivingEntity entity) {
        VitalityState state = state(entity);
        return isCritical(entity) ? -state.debt() : entity.getHealth();
    }

    public static double getCriticalCapacity(LivingEntity entity) {
        return ModAttributes.value(entity, "critical_health");
    }

    public static double getRemainingCriticalHealth(LivingEntity entity) {
        return isCritical(entity) ? Math.max(0, getCriticalCapacity(entity) - state(entity).debt()) : 0;
    }

    /** Write the proposed red health. Critical debt is applied here, including for direct bleeding ticks. */
    public static void applyDamageHealth(LivingEntity entity, float proposedHealth, DamageSource source) {
        applyDamageHealth(entity, proposedHealth, source, null);
    }

    public static void applyDamageHealth(LivingEntity entity, float proposedHealth, DamageSource source,
                                         @Nullable DamageContainer settlement) {
        if (entity instanceof DamageHealthOverride override && !DamageClassification.usesForcedDamageRules(source)
                && override.overrideDamageHealth(proposedHealth, source)) return;
        VitalityState before = state(entity);
        double next = before.critical() ? (double) proposedHealth - before.debt() : proposedHealth;
        double previous = getLogicalHealth(entity);
        if (replacePlayerHealth(entity, next, source)) {
            if (settlement != null) settlement.setNewDamage((float) Math.max(0, previous - getLogicalHealth(entity)));
            return;
        }
        if (next > 0) {
            rawHealth(entity, next);
            if (before.critical()) publishRecovery(entity);
            setState(entity, before.withHealth(false, 0));
            return;
        }
        boolean forced = DamageClassification.usesForcedDamageRules(source);
        double debt = Math.max(0, -next);
        double capacity = getCriticalCapacity(entity);
        if (!forced && capacity > 0 && debt < capacity) {
            // Vanilla normally tries the totem after setHealth. Try before entering the reserve so it wins.
            if (!before.critical() && ((VitalityAccess) entity).ctml$tryTotem(source)) return;
            setState(entity, before.withHealth(true, debt)); // Synchronize before vanilla HP becomes zero.
        } else {
            setState(entity, before.withHealth(false, 0));
        }
        rawHealth(entity, 0);
    }

    /** Direct public setters have the same reserve semantics, but never affect remote authoritative state. */
    public static boolean applyDirectHealth(LivingEntity entity, float health) {
        if (entity.level().isClientSide) return false;
        if (Float.isNaN(health)) health = 0;
        if (replacePlayerHealth(entity, health)) return true;
        VitalityState state = state(entity);
        if (health > 0) {
            if (state.critical()) {
                rawHealth(entity, health);
                publishRecovery(entity);
                setState(entity, state.withHealth(false, 0));
                return true;
            }
            return false;
        }
        double capacity = getCriticalCapacity(entity);
        double debt = Math.max(0, -(double) health);
        if (!((VitalityAccess) entity).ctml$isActuallyDead() && capacity > 0 && debt < capacity) {
            if (!state.critical() && ((VitalityAccess) entity).ctml$tryTotem(entity.damageSources().generic())) return true;
            setState(entity, state.withHealth(true, debt));
            rawHealth(entity, 0);
            return true;
        }
        if (state.critical()) setState(entity, state.withHealth(false, 0));
        return false;
    }

    /** Receives the already-cancelable/modified NeoForge healing event amount exactly once. */
    public static void applyHealing(LivingEntity entity, float eventAmount) {
        applyHealing(entity, eventAmount, null);
    }

    /** Preserve NeoForge cancellation and use exactly the settlement used by LivingEntity.heal. */
    public static void healFrom(@Nullable Entity healer, LivingEntity target, float amount) {
        if (healer == null) {
            target.heal(amount);
            return;
        }
        applyHealing(target, net.neoforged.neoforge.event.EventHooks.onLivingHeal(target, amount), healer);
    }

    private static void applyHealing(LivingEntity entity, float eventAmount, @Nullable Entity healer) {
        if (!(eventAmount > 0) || entity.level().isClientSide || !entity.isAlive()) return;
        double amount = finiteProduct(eventAmount, ModAttributes.value(entity, "healing_efficiency"));
        if (!(amount > 0)) return;
        double before = getLogicalHealth(entity);
        float maximum = entity.getMaxHealth();
        if (replacePlayerHealth(entity, before + amount)) return;
        settleHealing(entity, amount);
        if (healer != null)
            NeoForge.EVENT_BUS.post(new AttributedHealEvent(healer, entity, before, maximum, getLogicalHealth(entity)));
    }

    private static void settleHealing(LivingEntity entity, double amount) {
        VitalityState state = state(entity);
        boolean recovering = state.critical();
        if (state.critical()) {
            if (amount <= state.debt()) {
                setState(entity, state.withHealth(true, state.debt() - amount));
                return;
            }
            amount -= state.debt();
        }
        double health = entity.getHealth();
        double normal = Math.min(amount, Math.max(0, entity.getMaxHealth() - health));
        rawHealth(entity, health + normal);
        if (recovering) {
            if (!(entity.getHealth() > 0)) {
                // A positive double heal may round to zero in vanilla's float HP storage.
                setState(entity, state.withHealth(true, 0));
                return;
            }
            publishRecovery(entity);
            setState(entity, state.withHealth(false, 0));
        }
        double overflow = amount - normal;
        grantAbsorption(entity, overflow, ModAttributes.value(entity, "overheal"));
    }

    public static void grantAbsorption(LivingEntity entity, double amount, double poolCap) {
        if (entity.level().isClientSide || !entity.isAlive() || !Double.isFinite(amount) || !Double.isFinite(poolCap)) return;
        double grant = Math.min(amount, Math.max(0, poolCap - entity.getAbsorptionAmount()));
        if (grant > 0) {
            var state = state(entity);
            setState(entity, state.withAbsorption(state.absorption() + grant));
            rawAbsorption(entity, entity.getAbsorptionAmount() + grant);
        }
    }

    /** Generic pool reductions consume the owned contribution first; effect expiry uses its own cap path. */
    public static void setAbsorption(LivingEntity entity, float requested) {
        double amount = Double.isNaN(requested) ? 0 : Math.max(0, requested);
        VitalityState state = state(entity);
        double loss = Math.max(0, entity.getAbsorptionAmount() - amount);
        double owned = Math.max(0, state.absorption() - loss);
        if (!entity.level().isClientSide && owned != state.absorption()) {
            state = state.withAbsorption(owned);
            setState(entity, state);
        }
        double cap = Math.max(0, entity.getAttributeValue(Attributes.MAX_ABSORPTION)) + owned;
        rawAbsorption(entity, Math.min(amount, cap));
    }

    /** Preserve our contribution when vanilla absorption modifiers expire or lower their cap. */
    public static void absorptionAttributeChanged(LivingEntity entity) {
        double cap = Math.max(0, entity.getAttributeValue(Attributes.MAX_ABSORPTION)) + state(entity).absorption();
        if (entity.getAbsorptionAmount() > cap) rawAbsorption(entity, cap);
    }

    public static void validateCapacity(LivingEntity entity) {
        if (entity.level().isClientSide || !isCritical(entity)) return;
        double capacity = getCriticalCapacity(entity);
        if (capacity > 0 && state(entity).debt() < capacity) return;
        expireLife(entity);
    }

    /** End a temporary life without a damage hit. Still consult vanilla totems and the cancellable death event. */
    public static void expireLife(LivingEntity entity) {
        if (entity.level().isClientSide || ((VitalityAccess) entity).ctml$isActuallyDead()) return;
        DamageSource source = entity.damageSources().generic();
        if (((VitalityAccess) entity).ctml$tryTotem(source)) return;
        setState(entity, state(entity).withHealth(false, 0));
        rawHealth(entity, 0);
        entity.die(source);
    }

    public static void onActualDeath(LivingEntity entity) {
        if (((VitalityAccess) entity).ctml$isActuallyDead() && !entity.level().isClientSide) {
            setState(entity, VitalityState.EMPTY);
        }
    }

    private static boolean replacePlayerHealth(LivingEntity entity, double proposed) {
        return replacePlayerHealth(entity, proposed, null);
    }

    private static boolean replacePlayerHealth(LivingEntity entity, double proposed, @Nullable DamageSource source) {
        if (!(entity instanceof ServerPlayer player) || ((VitalityAccess) entity).ctml$isActuallyDead()) return false;
        var event = NeoForge.EVENT_BUS.post(new PlayerHealthChangeEvent(player, proposed, source));
        if (Float.isNaN(event.replacement())) return false;
        VitalityState before = state(entity);
        rawHealth(entity, event.replacement());
        if (before.critical()) {
            publishRecovery(entity);
            setState(entity, before.withHealth(false, 0));
        }
        return true;
    }

    private static double finiteProduct(double a, double b) {
        double value = a * b;
        return Double.isNaN(value) ? 0 : Math.clamp(value, 0, Double.MAX_VALUE);
    }

    private static void setState(LivingEntity entity, VitalityState next) {
        if (!next.equals(state(entity))) entity.setData(VitalityAttachments.STATE, next);
    }

    private static void publishRecovery(LivingEntity entity) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, VitalityRecoveryPayload.of(entity));
    }

    private static void rawHealth(LivingEntity entity, double value) {
        ((VitalityAccess) entity).ctml$setRawHealth((float) Math.clamp(value, 0, entity.getMaxHealth()));
    }

    private static void rawAbsorption(LivingEntity entity, double value) {
        ((VitalityAccess) entity).ctml$setRawAbsorption((float) Math.clamp(value, 0, Float.MAX_VALUE));
    }
}
