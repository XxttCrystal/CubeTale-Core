package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import com.xxttcrystal.cube_tale_magic_lib.mixin.effect.MobEffectDurationAccess;
import com.xxttcrystal.cube_tale_magic_lib.mixin.effect.LivingEffectUpdateAccess;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;

/** Forced applications bypass effect resistance while retaining explicit effect immunities. */
public final class ForcedEffects {
    private record Application(LivingEntity target, MobEffectInstance effect) {}
    private static final ThreadLocal<Application> CURRENT = new ThreadLocal<>();
    private static final List<BiPredicate<LivingEntity, MobEffectInstance>> IMMUNITIES = new ArrayList<>();

    private ForcedEffects() {}

    public static void registerImmunity(BiPredicate<LivingEntity, MobEffectInstance> immune) { IMMUNITIES.add(immune); }

    public static boolean isForced(LivingEntity target, MobEffectInstance effect) {
        var application = CURRENT.get();
        return application != null && application.target() == target && application.effect() == effect;
    }

    /** Preserve the explicit bypass while passing a normalized duration to vanilla. */
    public static boolean withDurationCopy(LivingEntity target, MobEffectInstance copy, java.util.function.BooleanSupplier action) {
        var previous = CURRENT.get();
        if (previous == null || previous.target() != target || !previous.effect().getEffect().equals(copy.getEffect()))
            throw new IllegalStateException("No matching forced application");
        CURRENT.set(new Application(target, copy));
        try { return action.getAsBoolean(); }
        finally { CURRENT.set(previous); }
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (MobEffectEvent.Applicable event) -> {
            if (isForced(event.getEntity(), event.getEffectInstance()))
                event.setResult(MobEffectEvent.Applicable.Result.APPLY);
        });
    }

    @SuppressWarnings("deprecation")
    public static boolean apply(LivingEntity target, MobEffectInstance effect, Entity source) {
        if (!target.canBeAffected(effect)
                || IMMUNITIES.stream().anyMatch(immune -> immune.test(target, effect))) return false;
        var previous = CURRENT.get();
        int duration = effect.getDuration();
        CURRENT.set(new Application(target, effect));
        try {
            boolean applied = target.addEffect(effect, source);
            if (effect.getEffect().value() instanceof TimedDebuff) return applied;
            var active = target.getEffect(effect.getEffect());
            if (active != null && !active.isInfiniteDuration() && (duration == -1 || active.getDuration() < duration)) {
                ((MobEffectDurationAccess)(Object)active).cubeMagic$setDuration(duration);
                ((LivingEffectUpdateAccess)(Object)target).cubeMagic$effectUpdated(active, false, source);
                applied = true;
            }
            return applied;
        }
        finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }
}
