package com.xxttcrystal.cube_tale_magic_lib.api.damage;

import com.xxttcrystal.cube_tale_magic_lib.api.combat.OffensiveSnapshot;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Factories preserve vanilla attribution and apply damage through LivingEntity.hurt. */
public final class DamageHelper {
    private DamageHelper() {}

    public static ClassifiedDamageSource source(Level level, ResourceKey<DamageType> type) {
        return source(level, type, null);
    }

    public static ClassifiedDamageSource source(
            Level level, ResourceKey<DamageType> type, @Nullable ResourceKey<DamageBranch> branch) {
        return source(level, type, branch, null, null, null);
    }

    public static ClassifiedDamageSource source(
            Level level,
            ResourceKey<DamageType> type,
            @Nullable ResourceKey<DamageBranch> branch,
            @Nullable Entity direct,
            @Nullable Entity causing,
            @Nullable Vec3 rawPosition) {
        var holder = Objects.requireNonNull(level, "level").registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(Objects.requireNonNull(type, "type"));
        return new ClassifiedDamageSource(holder, direct, causing, rawPosition, branch);
    }

    /** Saved attack attributes for delayed hits, including effects with no direct damage entity. */
    public static SnapshotDamageSource source(
            Level level,
            ResourceKey<DamageType> type,
            @Nullable ResourceKey<DamageBranch> branch,
            @Nullable Entity direct,
            @Nullable Entity causing,
            @Nullable Vec3 rawPosition,
            OffensiveSnapshot snapshot) {
        var holder = Objects.requireNonNull(level, "level").registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(Objects.requireNonNull(type, "type"));
        return new SnapshotDamageSource(holder, direct, causing, rawPosition, branch, snapshot);
    }

    /** Changes type/classification while preserving vanilla attribution, the raw position and attack attributes. */
    public static SnapshotDamageSource retype(
            LivingEntity target, DamageSource original, ResourceKey<DamageType> type,
            @Nullable ResourceKey<DamageBranch> branch) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(original, "original");
        return source(target.level(), type, branch, original.getDirectEntity(), original.getEntity(),
                original.sourcePositionRaw(), OffensiveSnapshot.fromSource(original));
    }

    public static boolean hurt(LivingEntity target, ResourceKey<DamageType> type, float amount) {
        return hurt(target, type, null, amount);
    }

    public static boolean hurt(
            LivingEntity target, ResourceKey<DamageType> type, @Nullable ResourceKey<DamageBranch> branch, float amount) {
        Objects.requireNonNull(target, "target");
        if (!Float.isFinite(amount) || amount < 0.0F) {
            throw new IllegalArgumentException("Damage amount must be finite and nonnegative: " + amount);
        }
        return target.hurt(source(target.level(), type, branch), amount);
    }
}
