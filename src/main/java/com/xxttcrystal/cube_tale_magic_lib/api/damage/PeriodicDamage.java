package com.xxttcrystal.cube_tale_magic_lib.api.damage;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;

/** Distinguishes effect ticks from instant damage even when both use minecraft:magic. */
public final class PeriodicDamage {
    public static final TagKey<DamageType> TAG = TagKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "is_periodic_damage"));
    private static final ThreadLocal<LivingEntity> TICK_TARGET = new ThreadLocal<>();

    private PeriodicDamage() {}

    public static boolean isPeriodic(LivingEntity target, DamageSource source) {
        return TICK_TARGET.get() == target || source.is(TAG);
    }

    public static Scope beginEffectTick(LivingEntity target) { return new Scope(target); }

    public static final class Scope implements AutoCloseable {
        private final LivingEntity previous = TICK_TARGET.get();
        private Scope(LivingEntity target) { TICK_TARGET.set(target); }
        @Override public void close() {
            if (previous == null) TICK_TARGET.remove();
            else TICK_TARGET.set(previous);
        }
    }
}
