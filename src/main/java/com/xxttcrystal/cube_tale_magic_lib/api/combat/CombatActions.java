package com.xxttcrystal.cube_tale_magic_lib.api.combat;

import com.xxttcrystal.cube_tale_magic_lib.api.attribute.AttributeMath;
import com.xxttcrystal.cube_tale_magic_lib.combat.CombatPipeline;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Explicit opt-in for a direct attack's critical hit and fixed life steal. Never replays hurt(). */
public final class CombatActions {
    private CombatActions() {}

    public static boolean hurt(Entity target, DamageSource source, float damage) {
        return hurt(target, source, damage, ItemStack.EMPTY);
    }

    public static boolean hurt(Entity target, DamageSource source, float damage, ItemStack weapon) {
        if (!Float.isFinite(damage) || damage < 0) throw new IllegalArgumentException("damage must be finite and nonnegative");
        try (var ignored = CombatPipeline.directAttack(target, source, weapon)) {
            return target.hurt(source, damage);
        }
    }

    public record CriticalResult(float damage, boolean critical) {}

    /** Separate from Minecraft's jumping critical; the caller may independently multiply both. */
    public static CriticalResult rollCritical(OffensiveSnapshot attributes, RandomSource random, float damage) {
        boolean critical = damage > 0 && random.nextDouble() < attributes.value("crit_chance");
        return new CriticalResult(critical ? AttributeMath.multiply(damage, attributes.value("crit_damage_multiplier"))
                : damage, critical);
    }

    /** Fixed healing amount, only when ordinary health or critical reserve was actually consumed. */
    public static boolean tryLifeSteal(LivingEntity attacker, boolean healthLost, double amount) {
        if (!healthLost || attacker.level().isClientSide || !attacker.isAlive() || !(amount > 0)) return false;
        attacker.heal(AttributeMath.amount(amount));
        return true;
    }

    public static boolean tryLifeSteal(LivingEntity attacker, boolean healthLost) {
        return tryLifeSteal(attacker, healthLost, ModAttributes.value(attacker, "life_steal"));
    }
}
