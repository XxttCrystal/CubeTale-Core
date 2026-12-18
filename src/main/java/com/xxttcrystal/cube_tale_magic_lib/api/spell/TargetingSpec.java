package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.function.BiPredicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Target acquisition and lock policy.
 *
 * @param kind what the spell targets; {@link SpellTarget.Kind#NONE} skips acquisition
 * @param range maximum distance from the caster's eyes, in blocks
 * @param requireLineOfSight acquisition and validation require an unobstructed line
 * @param required the cast fails with {@link CastFailure#NO_TARGET} when nothing is found
 * @param keepLocked validate the locked target during the chant and interrupt when it becomes invalid
 * @param leeway extra range tolerated while locked, so targets on the edge do not flicker out
 * @param aimAssist entity acquisition radius in blocks around the look ray (MOBA-style soft lock)
 * @param filter extra entity filter (caster, candidate)
 * @param ground {@link SpellTarget.Kind#POSITION} only: the point must rest on top of a block collision shape;
 *               see {@link TargetSelector#groundPoint}
 */
public record TargetingSpec(SpellTarget.Kind kind, double range, boolean requireLineOfSight, boolean required,
                            boolean keepLocked, double leeway, double aimAssist,
                            BiPredicate<LivingEntity, Entity> filter, boolean ground, boolean dropFromAir) {
    public static final BiPredicate<LivingEntity, Entity> LIVING_OTHERS = (caster, entity) ->
            entity != caster && entity instanceof LivingEntity living && living.isAlive() && !entity.isSpectator();
    public static final TargetingSpec NONE = new TargetingSpec(SpellTarget.Kind.NONE, 0, false, false, false, 0, 0, LIVING_OTHERS);
    public static final TargetingSpec SELF = new TargetingSpec(SpellTarget.Kind.SELF, 0, false, false, false, 0, 0, LIVING_OTHERS);

    public TargetingSpec {
        if (!(range >= 0 && leeway >= 0 && aimAssist >= 0)) throw new IllegalArgumentException("negative targeting distances");
        java.util.Objects.requireNonNull(kind, "kind");
        java.util.Objects.requireNonNull(filter, "filter");
        if (ground && kind != SpellTarget.Kind.POSITION) throw new IllegalArgumentException("ground targeting needs POSITION");
        if (dropFromAir && !ground) throw new IllegalArgumentException("air projection requires ground targeting");
    }

    public TargetingSpec(SpellTarget.Kind kind, double range, boolean requireLineOfSight, boolean required,
                         boolean keepLocked, double leeway, double aimAssist,
                         BiPredicate<LivingEntity, Entity> filter, boolean ground) {
        this(kind, range, requireLineOfSight, required, keepLocked, leeway, aimAssist, filter, ground, false);
    }

    public TargetingSpec(SpellTarget.Kind kind, double range, boolean requireLineOfSight, boolean required,
                         boolean keepLocked, double leeway, double aimAssist, BiPredicate<LivingEntity, Entity> filter) {
        this(kind, range, requireLineOfSight, required, keepLocked, leeway, aimAssist, filter, false);
    }

    public static TargetingSpec entity(double range) {
        return new TargetingSpec(SpellTarget.Kind.ENTITY, range, true, true, true, 2, 0.6, LIVING_OTHERS);
    }

    public static TargetingSpec block(double range) {
        return new TargetingSpec(SpellTarget.Kind.BLOCK, range, true, true, false, 0, 0, LIVING_OTHERS);
    }

    /** Free position: the look-ray hit, or the point at full range when nothing is hit. */
    public static TargetingSpec position(double range) {
        return new TargetingSpec(SpellTarget.Kind.POSITION, range, true, false, false, 0, 0, LIVING_OTHERS);
    }

    /**
     * Point on solid ground within {@code range}: the look ray must hit a block. A top face is used as is; a side or
     * bottom face drops straight down to the first surface below. Aiming at the air fails with
     * {@link CastFailure#NO_GROUND}; nothing is placed in the air.
     */
    public static TargetingSpec ground(double range) {
        return new TargetingSpec(SpellTarget.Kind.POSITION, range, true, true, false, 0, 0, LIVING_OTHERS, true);
    }

    /** As ground targeting, but a missed look ray may project its air endpoint vertically down to solid ground. */
    public static TargetingSpec fallingGround(double range) {
        return new TargetingSpec(SpellTarget.Kind.POSITION, range, true, true, false, 0, 0,
                LIVING_OTHERS, true, true);
    }

    public TargetingSpec optional() { return new TargetingSpec(kind, range, requireLineOfSight, false, keepLocked, leeway, aimAssist, filter, ground, dropFromAir); }
    public TargetingSpec unlocked() { return new TargetingSpec(kind, range, requireLineOfSight, required, false, leeway, aimAssist, filter, ground, dropFromAir); }
    public TargetingSpec ignoringWalls() { return new TargetingSpec(kind, range, false, required, keepLocked, leeway, aimAssist, filter, ground, dropFromAir); }
    public TargetingSpec retainingLockBeyondRange() {
        return new TargetingSpec(kind, range, requireLineOfSight, required, keepLocked, Double.POSITIVE_INFINITY,
                aimAssist, filter, ground, dropFromAir);
    }

    public TargetingSpec withAimAssist(double radius) { return new TargetingSpec(kind, range, requireLineOfSight, required, keepLocked, leeway, radius, filter, ground, dropFromAir); }
    public TargetingSpec filtered(BiPredicate<LivingEntity, Entity> extra) {
        return new TargetingSpec(kind, range, requireLineOfSight, required, keepLocked, leeway, aimAssist, filter.and(extra), ground, dropFromAir);
    }

    /** Validation distance while locked. */
    public double lockedRange() { return range + leeway; }
}
