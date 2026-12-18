package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.Optional;
import java.util.function.BiPredicate;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Default look-ray target acquisition and lock validation. Usable from any side. */
public final class TargetSelector {
    private static volatile BiPredicate<LivingEntity, Entity> lockFilter = (caster, target) -> true;

    private TargetSelector() {}

    /** Register on both sides during common setup. Filters affect acquisition and tracking, never damage. */
    public static synchronized void registerLockFilter(BiPredicate<LivingEntity, Entity> filter) {
        lockFilter = lockFilter.and(filter);
    }

    /** Additional lock eligibility only. Keep the caller's own range, allegiance and visibility rules. */
    public static boolean canLock(LivingEntity caster, Entity target) {
        return caster == target || lockFilter.test(caster, target);
    }

    /** Position targets have no lock to break. Missing entities retain their normal spell semantics. */
    public static boolean lockBlocked(LivingEntity caster, SpellTarget target) {
        if (!(target instanceof SpellTarget.EntityTarget lock)) return false;
        Entity entity = lock.resolve(caster.level());
        return entity != null && !canLock(caster, entity);
    }

    public static SpellTarget acquire(LivingEntity caster, TargetingSpec spec) {
        return switch (spec.kind()) {
            case NONE -> SpellTarget.NONE;
            case SELF -> SpellTarget.SELF;
            case ENTITY -> acquireEntity(caster, spec);
            case BLOCK -> {
                BlockHitResult hit = clip(caster, spec.range());
                yield hit.getType() == HitResult.Type.BLOCK
                        ? new SpellTarget.BlockTarget(hit.getBlockPos(), hit.getDirection()) : SpellTarget.NONE;
            }
            case POSITION -> {
                BlockHitResult hit = clip(caster, spec.range());
                if (spec.ground()) {
                    Vec3 ground = hit.getType() == HitResult.Type.BLOCK ? groundPoint(caster.level(), hit, spec.range())
                            : spec.dropFromAir() ? fallingGroundPoint(caster.level(), hit.getLocation(), spec.range() * 2) : null;
                    yield ground == null ? SpellTarget.NONE : new SpellTarget.PositionTarget(ground);
                }
                yield new SpellTarget.PositionTarget(hit.getType() == HitResult.Type.BLOCK ? hit.getLocation()
                        : caster.getEyePosition().add(caster.getViewVector(1).scale(spec.range())));
            }
        };
    }

    /**
     * End of the caster's look ray within {@code range}: the first targetable entity ({@code filter}) or block it
     * meets, otherwise the point at full range. Projectile spells aim at this point so shots converge on what the
     * caster looks at, entities included.
     */
    public static Vec3 aimPoint(LivingEntity caster, double range, java.util.function.BiPredicate<LivingEntity, Entity> filter) {
        Vec3 eye = caster.getEyePosition();
        Vec3 look = caster.getViewVector(1);
        BlockHitResult block = clip(caster, range);
        Vec3 end = block.getType() == HitResult.Type.BLOCK ? block.getLocation() : eye.add(look.scale(range));
        AABB box = caster.getBoundingBox().expandTowards(look.scale(range)).inflate(1);
        var entity = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(caster, eye, end, box,
                candidate -> canLock(caster, candidate) && filter.test(caster, candidate) && candidate.isPickable(),
                eye.distanceToSqr(end));
        return entity != null ? entity.getLocation() : end;
    }

    /** {@link #aimPoint} as a position target, for {@link TargetRule#withSelector}. */
    public static TargetRule.Selector aimSelector(double range) {
        return context -> new SpellTarget.PositionTarget(aimPoint(context.caster(), range, TargetingSpec.LIVING_OTHERS));
    }

    /** First failure for a target against the acquisition ({@code locked = false}) or lock range. */
    public static Optional<CastFailure> validate(LivingEntity caster, TargetingSpec spec, SpellTarget target, boolean locked) {
        double range = locked ? spec.lockedRange() : spec.range();
        Vec3 eye = caster.getEyePosition();
        switch (target) {
            case SpellTarget.None none -> {
                if (!spec.required()) return Optional.empty();
                return Optional.of(spec.ground() ? CastFailure.NO_GROUND : CastFailure.NO_TARGET);
            }
            case SpellTarget.Self self -> { return Optional.empty(); }
            case SpellTarget.EntityTarget entityTarget -> {
                Entity entity = entityTarget.resolve(caster.level());
                if (entity == null || !entity.isAlive() || entity.level() != caster.level()
                        || !canLock(caster, entity) || !spec.filter().test(caster, entity)) return Optional.of(CastFailure.NO_TARGET);
                if (closest(entity.getBoundingBox(), eye).distanceTo(eye) > range) return Optional.of(CastFailure.TARGET_OUT_OF_RANGE);
                if (spec.requireLineOfSight() && !caster.hasLineOfSight(entity)) return Optional.of(CastFailure.NO_LINE_OF_SIGHT);
                return Optional.empty();
            }
            default -> {
                Vec3 point = target.position(caster.level()).orElse(null);
                if (point == null) return Optional.of(CastFailure.NO_TARGET);
                if (point.distanceTo(eye) > range + 0.01) return Optional.of(CastFailure.TARGET_OUT_OF_RANGE);
                if (spec.ground() && !onGround(caster.level(), point)) return Optional.of(CastFailure.NO_GROUND);
                if (spec.requireLineOfSight() && target instanceof SpellTarget.PositionTarget) {
                    BlockHitResult hit = caster.level().clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE, caster));
                    if (hit.getType() == HitResult.Type.BLOCK && hit.getLocation().distanceTo(point) > 0.05)
                        return Optional.of(CastFailure.NO_LINE_OF_SIGHT);
                }
                return Optional.empty();
            }
        }
    }

    /**
     * Ground point for a look-ray block hit: a top face is used directly; otherwise the point steps 0.1 block off
     * the hit face and drops straight down at most {@code maxDrop} blocks to the first collision surface. Null for a
     * miss or nothing below. Any non-empty collision top counts, so slabs, stairs and carpets are ground too.
     */
    @Nullable
    public static Vec3 groundPoint(Level level, BlockHitResult hit, double maxDrop) {
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        if (hit.getDirection() == Direction.UP) return hit.getLocation();
        Vec3 start = hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(0.1));
        return fallingGroundPoint(level, start, maxDrop);
    }

    /** Projects an air coordinate straight down without changing X/Z; final spell range is validated separately. */
    @Nullable
    public static Vec3 fallingGroundPoint(Level level, Vec3 airPoint, double maxDrop) {
        if (!Double.isFinite(maxDrop) || maxDrop < 0) throw new IllegalArgumentException("invalid ground drop");
        if (onGround(level, airPoint)) return airPoint;
        double bottom = Math.max(level.getMinBuildHeight(), airPoint.y - maxDrop);
        if (bottom >= airPoint.y) return null;
        BlockHitResult down = level.clip(new ClipContext(airPoint, new Vec3(airPoint.x, bottom, airPoint.z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return down.getType() == HitResult.Type.BLOCK && down.getDirection() == Direction.UP ? down.getLocation() : null;
    }

    /** True when {@code point} rests on top of a collision shape (within 0.05 block). */
    public static boolean onGround(Level level, Vec3 point) {
        BlockHitResult hit = level.clip(new ClipContext(point.add(0, 0.05, 0), point.add(0, -0.05, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.UP;
    }

    private static SpellTarget acquireEntity(LivingEntity caster, TargetingSpec spec) {
        // AI casters use their combat target when it is acceptable.
        if (caster instanceof Mob mob && mob.getTarget() != null) {
            SpellTarget aiTarget = SpellTarget.EntityTarget.of(mob.getTarget());
            if (validate(caster, spec, aiTarget, false).isEmpty()) return aiTarget;
        }
        Vec3 eye = caster.getEyePosition();
        Vec3 look = caster.getViewVector(1);
        Vec3 end = eye.add(look.scale(spec.range()));
        if (spec.requireLineOfSight()) {
            BlockHitResult wall = clip(caster, spec.range());
            if (wall.getType() == HitResult.Type.BLOCK) end = wall.getLocation();
        }
        AABB search = caster.getBoundingBox().expandTowards(look.scale(spec.range())).inflate(1 + spec.aimAssist());
        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        for (Entity candidate : caster.level().getEntities(caster, search,
                entity -> canLock(caster, entity) && spec.filter().test(caster, entity))) {
            AABB box = candidate.getBoundingBox().inflate(candidate.getPickRadius());
            Optional<Vec3> direct = box.contains(eye) ? Optional.of(eye) : box.clip(eye, end);
            double score;
            if (direct.isPresent()) {
                score = direct.get().distanceTo(eye);
            } else if (spec.aimAssist() > 0) {
                Optional<Vec3> assisted = box.inflate(spec.aimAssist()).clip(eye, end);
                if (assisted.isEmpty()) continue;
                // Soft-lock candidates rank after direct hits at the same distance.
                score = assisted.get().distanceTo(eye) + spec.range();
            } else {
                continue;
            }
            if (spec.requireLineOfSight() && !caster.hasLineOfSight(candidate)) continue;
            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best == null ? SpellTarget.NONE : SpellTarget.EntityTarget.of(best);
    }

    private static BlockHitResult clip(LivingEntity caster, double range) {
        Vec3 eye = caster.getEyePosition();
        return caster.level().clip(new ClipContext(eye, eye.add(caster.getViewVector(1).scale(range)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
    }

    private static Vec3 closest(AABB box, Vec3 point) {
        return new Vec3(Math.clamp(point.x, box.minX, box.maxX), Math.clamp(point.y, box.minY, box.maxY),
                Math.clamp(point.z, box.minZ, box.maxZ));
    }
}
