package com.xxttcrystal.cube_tale_magic_lib.utility;

import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import net.minecraft.world.entity.LivingEntity;

/** Eligibility only: ordinary jump controls and vanilla flight restrictions still apply. */
public final class FlightRules {
    private FlightRules() {}

    public static boolean hasElytraFlight(LivingEntity entity) {
        return ModAttributes.value(entity, "elytra_flight") > 0;
    }

    public static boolean hasCreativeFlight(LivingEntity entity) {
        return ModAttributes.value(entity, "creative_flight") > 0;
    }
}
