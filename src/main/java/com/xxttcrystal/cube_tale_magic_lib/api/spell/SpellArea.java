package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Area selection helpers for spells that hit a region rather than a locked target. */
public final class SpellArea {
    private SpellArea() {}

    /**
     * Entities intersected by the caster's body translated in a straight line from {@code from} to {@code to}.
     * Horizontal padding widens the corridor without changing its height. Each entity is returned once;
     * a diagonal movement uses the actual swept box, not its larger enclosing axis-aligned query box.
     */
    public static List<Entity> inSweep(LivingEntity caster, Vec3 from, Vec3 to, double horizontalPadding,
                                        BiPredicate<LivingEntity, Entity> filter) {
        if (!Double.isFinite(horizontalPadding) || horizontalPadding < 0)
            throw new IllegalArgumentException("invalid sweep padding");
        AABB body = caster.getBoundingBox().move(from.subtract(caster.position()))
                .inflate(horizontalPadding, 0, horizontalPadding);
        Vec3 delta = to.subtract(from);
        AABB query = body.expandTowards(delta).inflate(1e-7);
        return caster.level().getEntities(caster, query, entity -> filter.test(caster, entity)
                && intersectsSweep(body, delta, entity.getBoundingBox()));
    }

    /** Pure geometry used by {@link #inSweep}; contact with the translated body's boundary counts. */
    public static boolean intersectsSweep(AABB body, Vec3 displacement, AABB target) {
        Vec3 centre = body.getCenter();
        AABB expanded = target.inflate(body.getXsize() / 2, body.getYsize() / 2, body.getZsize() / 2)
                .inflate(1e-7);
        return expanded.contains(centre) || expanded.contains(centre.add(displacement))
                || expanded.clip(centre, centre.add(displacement)).isPresent();
    }

    /**
     * Entities whose bounding boxes intersect a sphere, matching {@link SpellIndicator#sphere}.
     * Includes the caster when accepted by {@code filter}, so the same helper supports allied healing.
     */
    public static List<Entity> inSphere(LivingEntity caster, Vec3 centre, double radius,
                                         BiPredicate<LivingEntity, Entity> filter) {
        return inSphere(caster.level(), centre, radius, entity -> filter.test(caster, entity));
    }

    /** World-based variant for persistent effects whose caster is no longer loaded. */
    public static List<Entity> inSphere(Level level, Vec3 centre, double radius, Predicate<Entity> filter) {
        if (!Double.isFinite(radius) || radius < 0) throw new IllegalArgumentException("invalid sphere radius");
        double radiusSquared = radius * radius;
        AABB bounds = new AABB(centre, centre).inflate(radius);
        return level.getEntities((Entity) null, bounds, entity -> {
            if (!filter.test(entity)) return false;
            AABB box = entity.getBoundingBox();
            double x = Math.clamp(centre.x, box.minX, box.maxX) - centre.x;
            double y = Math.clamp(centre.y, box.minY, box.maxY) - centre.y;
            double z = Math.clamp(centre.z, box.minZ, box.maxZ) - centre.z;
            return x * x + y * y + z * z <= radiusSquared;
        });
    }

    /**
     * Entities inside the rectangle that {@link SpellIndicator#line(float, float, int)} draws: it starts at the caster's
     * feet and runs {@code depth} blocks along the head yaw, {@code width} blocks wide and {@code height} blocks tall.
     * An entity counts when its bounding box overlaps the rectangle (its horizontal half-width is added to both axes).
     */
    public static List<Entity> inFrontRect(LivingEntity caster, double width, double depth, double height,
                                           BiPredicate<LivingEntity, Entity> filter) {
        return inRect(caster, caster.position(), caster.getYHeadRot(), width, depth, height, filter);
    }

    /** As {@link #inFrontRect}, from an explicit origin (rectangle's near edge centre, at its bottom) and yaw in degrees. */
    public static List<Entity> inRect(LivingEntity caster, Vec3 origin, float yawDegrees, double width, double depth,
                                      double height, BiPredicate<LivingEntity, Entity> filter) {
        double yaw = Math.toRadians(-yawDegrees);
        Vec3 forward = new Vec3(Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 side = new Vec3(forward.z, 0, -forward.x);
        double half = width / 2;
        Vec3 far = origin.add(forward.scale(depth));
        AABB bounds = new AABB(origin, far.add(0, height, 0)).inflate(half + 2, 0, half + 2);
        return caster.level().getEntities(caster, bounds, entity -> {
            if (!filter.test(caster, entity)) return false;
            AABB box = entity.getBoundingBox();
            if (box.maxY < origin.y || box.minY > origin.y + height) return false;
            double radius = box.getXsize() / 2;
            Vec3 offset = box.getCenter().subtract(origin);
            double along = offset.x * forward.x + offset.z * forward.z;
            double across = offset.x * side.x + offset.z * side.z;
            return along >= -radius && along <= depth + radius && Math.abs(across) <= half + radius;
        });
    }
}
