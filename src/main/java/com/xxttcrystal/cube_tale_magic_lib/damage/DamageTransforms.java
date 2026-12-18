package com.xxttcrystal.cube_tale_magic_lib.damage;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageTransformEvent;
import com.xxttcrystal.cube_tale_magic_lib.combat.CombatPipeline;
import com.xxttcrystal.cube_tale_magic_lib.mixin.combat.LivingDamageFramesAccess;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerPlayer;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.TotemSurvivalStudy;
import net.neoforged.neoforge.common.NeoForge;

/** Internal entry hook; the original attack runs once, followed by explicitly registered reaction components. */
public final class DamageTransforms {
    private DamageTransforms() {}

    public static boolean hurt(LivingEntity target, DamageSource source, float amount, Operation<Boolean> original) {
        if (target.hasEffect(com.xxttcrystal.cube_tale_magic_lib.effect.Invulnerability.EFFECT)) return false;
        if (target.level().isClientSide) return original.call(source, amount);
        // This boundary owns all primary/reaction components. Learning cannot commit at an inner
        // Player.hurt wrapper: a totem may save the primary while a later component still kills.
        try (var call = target instanceof ServerPlayer player ? TotemSurvivalStudy.begin(player) : null) {
            boolean accepted = hurtComponents(target, source, amount, original);
            if (call != null) call.completed(accepted);
            return accepted;
        }
    }

    private static boolean hurtComponents(LivingEntity target, DamageSource source, float amount, Operation<Boolean> original) {
        var event = NeoForge.EVENT_BUS.post(new DamageTransformEvent(target, source, amount));
        if (event.isCanceled()) {
            for (var callback : event.getAfterDamageCallbacks()) callback.accept(false);
            return false;
        }
        var secondary = event.getSecondaryDamage();
        boolean accepted;
        if (secondary.isEmpty()) {
            accepted = primary(target, source, event, original);
        } else {
            DamageFrames frames = new DamageFrames(target);
            try {
                accepted = primary(target, source, event, original);
                boolean primaryAccepted = accepted;
                frames.record(accepted);
                for (var component : secondary) {
                    if (event.requiresPrimaryHit(component) && !primaryAccepted) continue;
                    frames.restore();
                    try (var ignored = event.isMeleeComponent(component) && CombatPipeline.isDirectAttack(target, source)
                            ? CombatPipeline.directAttack(target, component.source())
                            : CombatPipeline.reactionDamage(target, component.source())) {
                        boolean componentAccepted = target.hurt(component.source(), component.amount());
                        frames.record(componentAccepted);
                        accepted |= componentAccepted;
                    }
                }
            } finally {
                frames.finish();
            }
        }
        for (var callback : event.getAfterDamageCallbacks()) callback.accept(accepted);
        return accepted;
    }

    private static boolean primary(LivingEntity target, DamageSource source, DamageTransformEvent event,
                                   Operation<Boolean> original) {
        DamageSource transformed = event.getSource();
        if (transformed != source) {
            // Copy both positive and negative eligibility when a conversion changes source identity/type.
            try (var ignored = CombatPipeline.isDirectAttack(target, source)
                    ? CombatPipeline.directAttack(target, transformed, CombatPipeline.attackWeapon(target, source))
                    : CombatPipeline.reactionDamage(target, transformed)) {
                return original.call(transformed, event.getAmount());
            }
        }
        return original.call(transformed, event.getAmount());
    }

    /** Every component independently respects the frames/threshold that existed before this reaction. */
    private static final class DamageFrames {
        private final LivingEntity target;
        private final LivingDamageFramesAccess access;
        private final int initialTicks;
        private final float initialThreshold;
        private int finalTicks;
        private double thresholdSum;
        private boolean processed;

        DamageFrames(LivingEntity target) {
            this.target = target;
            this.access = (LivingDamageFramesAccess)target;
            this.initialTicks = target.invulnerableTime;
            this.initialThreshold = access.cubeMagic$getLastHurt();
            this.finalTicks = initialTicks;
        }

        void restore() {
            target.invulnerableTime = initialTicks;
            access.cubeMagic$setLastHurt(initialThreshold);
        }

        void record(boolean accepted) {
            float threshold = access.cubeMagic$getLastHurt();
            finalTicks = Math.max(finalTicks, target.invulnerableTime);
            // A rejected immunity/dodge/cooldown call leaves both fields unchanged and contributes no threshold.
            if (accepted || target.invulnerableTime != initialTicks || threshold != initialThreshold) {
                thresholdSum += Math.max(0, threshold);
                processed = true;
            }
        }

        void finish() {
            target.invulnerableTime = Math.max(finalTicks, target.invulnerableTime);
            if (processed) {
                double threshold = initialTicks > 10 ? Math.max(initialThreshold, thresholdSum) : thresholdSum;
                access.cubeMagic$setLastHurt((float)Math.min(Float.MAX_VALUE, threshold));
            } else {
                access.cubeMagic$setLastHurt(initialThreshold);
            }
        }
    }
}
