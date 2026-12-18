package com.xxttcrystal.cube_tale_magic_lib.api.combat;

import com.xxttcrystal.cube_tale_magic_lib.combat.ProjectileCombatData;
import com.xxttcrystal.cube_tale_magic_lib.config.CombatConfig;
import java.util.Objects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/** Integration point for direct damaging custom shots. Launch velocity is multiplied only once. */
public final class ProjectileCombat {
    private ProjectileCombat() {}

    public static OffensiveSnapshot capture(Projectile projectile) { return resnapshot(projectile); }

    public static OffensiveSnapshot snapshot(Projectile projectile) {
        var data = (ProjectileCombatData)projectile;
        OffensiveSnapshot snapshot = data.cubeMagic$getSnapshot();
        if (snapshot == null) snapshot = resnapshot(projectile);
        return snapshot;
    }

    /** Owner transfers replace offensive attributes without accelerating the projectile again. */
    public static OffensiveSnapshot resnapshot(Projectile projectile) {
        OffensiveSnapshot snapshot = OffensiveSnapshot.capture(
                projectile.getOwner() instanceof LivingEntity owner ? owner : null);
        ((ProjectileCombatData)projectile).cubeMagic$setSnapshot(snapshot);
        return snapshot;
    }

    public static void ownerChanged(Projectile projectile) {
        OffensiveSnapshot previous = ((ProjectileCombatData)projectile).cubeMagic$getSnapshot();
        var owner = projectile.getOwner();
        if (previous == null || !Objects.equals(previous.owner(), owner == null ? null : owner.getUUID()))
            resnapshot(projectile);
    }

    /** Call after setting the complete initial movement vector; all later calls are harmless. */
    public static void launch(Projectile projectile) {
        var data = (ProjectileCombatData)projectile;
        if (data.cubeMagic$isVelocityApplied()) return;
        // Spawn/motion packets already carry the server's multiplied vector. Never scale it a second time.
        if (projectile.level().isClientSide) {
            data.cubeMagic$setVelocityApplied(true);
            return;
        }
        OffensiveSnapshot launchAttributes = projectile.getOwner() instanceof LivingEntity
                ? resnapshot(projectile) : snapshot(projectile);
        double multiplier = launchAttributes.value("projectile_velocity_multiplier");
        Vec3 velocity = projectile.getDeltaMovement();
        projectile.setDeltaMovement(new Vec3(component(velocity.x, multiplier),
                component(velocity.y, multiplier), component(velocity.z, multiplier)));
        enforceVelocityLimit(projectile);
        data.cubeMagic$setVelocityApplied(true);
    }

    /** Direct-hit adapter for custom damage types. The source must retain this projectile as direct entity. */
    public static boolean hurt(net.minecraft.world.entity.Entity target, Projectile projectile,
            net.minecraft.world.damagesource.DamageSource source, float damage) {
        if (source.getDirectEntity() != projectile)
            throw new IllegalArgumentException("The damage source must reference the projectile");
        snapshot(projectile);
        return CombatActions.hurt(target, source, damage);
    }

    /** Limits vector length while preserving direction; the caller chooses the runtime speed budget. */
    public static Vec3 limitVelocity(Vec3 velocity, double maximumSpeed) {
        if (!Double.isFinite(maximumSpeed) || maximumSpeed < 0)
            throw new IllegalArgumentException("maximumSpeed must be finite and nonnegative");
        if (!Double.isFinite(velocity.x) || !Double.isFinite(velocity.y) || !Double.isFinite(velocity.z))
            return Vec3.ZERO;
        if (maximumSpeed == 0) return Vec3.ZERO;
        double length = Math.hypot(Math.hypot(velocity.x, velocity.y), velocity.z);
        return length > maximumSpeed ? velocity.scale(maximumSpeed / length) : velocity;
    }

    public static void enforceVelocityLimit(Projectile projectile) {
        projectile.setDeltaMovement(limitVelocity(projectile.getDeltaMovement(), CombatConfig.maximumProjectileSpeed()));
    }

    private static double component(double value, double multiplier) {
        double result = value * multiplier;
        if (Double.isNaN(result)) return 0;
        return Math.max(-Float.MAX_VALUE, Math.min(Float.MAX_VALUE, result));
    }
}
