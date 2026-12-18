package com.xxttcrystal.cube_tale_magic_lib.api.vitality;

import net.minecraft.world.damagesource.DamageSource;

/**
 * Implemented by a living entity that takes over the final health write of ordinary damage, for example a training
 * dummy that keeps its configured health. Called once at the vanilla health subtraction, after reductions,
 * absorption and the pre-damage events; {@code LivingDamageEvent.Post} still fires with the full amount. Forced
 * damage (void, generic kill) is never offered, so it always reaches the normal health and death rules.
 */
public interface DamageHealthOverride {
    /** @return true to skip the health write and the critical-health/totem handling of this hit. */
    boolean overrideDamageHealth(float proposedHealth, DamageSource source);
}
