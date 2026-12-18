package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import com.xxttcrystal.cube_tale_magic_lib.mixin.effect.LivingEffectUpdateAccess;
import com.xxttcrystal.cube_tale_magic_lib.mixin.effect.MobEffectDurationAccess;
import java.util.Objects;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

/** Server-side duration changes on the existing effect instance and its hidden fallback chain. */
public final class EffectDurations {
    private EffectDurations() {}

    /**
     * Subtracts ticks from every finite duration, leaving infinite durations unchanged. A surviving hidden
     * effect replaces an exhausted active tier; a fully exhausted chain stays at zero until native expiry.
     * Returns whether any stored duration changed. No effect is removed, re-added or passed through an add gate.
     */
    public static boolean shorten(LivingEntity entity, Holder<MobEffect> effect, int ticks) {
        Objects.requireNonNull(entity, "entity");
        Objects.requireNonNull(effect, "effect");
        if (ticks < 0) throw new IllegalArgumentException("Duration reduction must be nonnegative: " + ticks);
        if (ticks == 0 || entity.level().isClientSide) return false;
        MobEffectInstance active = entity.getEffect(effect);
        if (active == null) return false;

        boolean changed = false;
        for (MobEffectInstance current = active; current != null;
             current = ((MobEffectDurationAccess)current).cubeMagic$getHiddenEffect()) {
            if (!current.isInfiniteDuration() && current.getDuration() > 0) {
                ((MobEffectDurationAccess)current).cubeMagic$setDuration(Math.max(0, current.getDuration() - ticks));
                changed = true;
            }
        }
        if (!changed) return false;

        // Native tick does not enter its hidden-promotion branch if the active duration is already zero.
        // Discard exhausted hidden tiers, and promote the first survivor now instead of losing that fallback.
        for (MobEffectInstance current = active; current != null;) {
            MobEffectDurationAccess access = (MobEffectDurationAccess)current;
            MobEffectInstance hidden = access.cubeMagic$getHiddenEffect();
            while (hidden != null && !hidden.isInfiniteDuration() && hidden.getDuration() <= 0) {
                hidden = ((MobEffectDurationAccess)hidden).cubeMagic$getHiddenEffect();
            }
            access.cubeMagic$setHiddenEffect(hidden);
            current = hidden;
        }

        MobEffectDurationAccess access = (MobEffectDurationAccess)active;
        MobEffectInstance hidden = access.cubeMagic$getHiddenEffect();
        boolean promoted = active.getDuration() == 0 && hidden != null;
        if (promoted) {
            access.cubeMagic$copyDetails(hidden);
            access.cubeMagic$setHiddenEffect(((MobEffectDurationAccess)hidden).cubeMagic$getHiddenEffect());
        }
        ((LivingEffectUpdateAccess)entity).cubeMagic$effectUpdated(active, promoted, null);
        return true;
    }
}
