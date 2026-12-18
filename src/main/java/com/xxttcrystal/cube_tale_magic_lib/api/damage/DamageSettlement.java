package com.xxttcrystal.cube_tale_magic_lib.api.damage;

import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/**
 * Final settled damage of one hit, read from {@code LivingDamageEvent.Post}: the health/critical-reserve deduction
 * plus the absorption actually consumed. Overkill is included; armor and resistance reductions are not. The same
 * value drives the damage numbers and the training dummy report.
 */
public record DamageSettlement(double health, double absorbed, ResourceKey<DamageBranch> branch) {
    public static DamageSettlement of(LivingDamageEvent.Post event) {
        // All damage types, including true damage, can consume absorption.
        return new DamageSettlement(positiveFinite(event.getNewDamage()),
                positiveFinite(event.getReduction(DamageContainer.Reduction.ABSORPTION)),
                DamageClassification.branch(event.getSource()));
    }

    public double total() { return health + absorbed; }

    private static double positiveFinite(float value) {
        return Float.isFinite(value) && value > 0 ? value : 0;
    }
}
