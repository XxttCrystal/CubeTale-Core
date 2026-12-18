package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Block-only swept motion for a ground wave sample. No entities are moved and no chunks are loaded. */
public final class SurfaceWaveMotion {
    private static final double EPS = 1e-6, CLEARANCE = 1e-4, SECTION = 0.25;
    private SurfaceWaveMotion() {}

    /** Feet position at either end of an actually traversed section, including steps and reflections. */
    public record Segment(Vec3 from, Vec3 to) {}
    public record Result(Vec3 position, Vec3 direction, List<Segment> segments, int reflections, boolean stopped) {
        public Result { segments = List.copyOf(segments); }
    }
    private record Hit(double distance, Vec3 normal, AABB obstacle) {}

    /**
     * Advances one horizontal wave sample. Short substeps follow ground up/down by at most {@code maxStep};
     * a higher obstacle reflects the remaining movement against its collision face. Width is a radius and height
     * extends above the feet. A finite iteration budget stops trapped samples. Missing chunks/world bounds stop
     * rather than reflect, so this method never forces terrain to load.
     */
    public static Result advance(Level level, Vec3 start, Vec3 direction, double distance,
                                 double radius, double height, double maxStep) {
        if (!finite(start) || !finite(direction) || !Double.isFinite(distance) || distance < 0 || distance > 64
                || !Double.isFinite(radius) || radius <= 0 || radius > 2 || !Double.isFinite(height) || height <= 0
                || height > 8 || !Double.isFinite(maxStep) || maxStep < 0 || maxStep > 4)
            throw new IllegalArgumentException("finite, bounded surface wave dimensions and movement required");
        Vec3 unit = new Vec3(direction.x, 0, direction.z).normalize();
        var path = new ArrayList<Segment>();
        Vec3 position = start;
        int reflections = 0;
        if (unit.lengthSqr() < EPS) return new Result(position, unit, path, 0, true);
        double remaining = distance;
        while (remaining > EPS) {
            double section = Math.min(SECTION, remaining), left = section;
            int contacts = 0;
            while (left > EPS) {
                AABB body = body(position, radius, height);
                AABB query = body.expandTowards(unit.scale(left)).inflate(CLEARANCE);
                if (!available(level, query) || !level.noBlockCollision(null, body))
                    return new Result(position, unit, path, reflections, true);
                Hit hit = first(level, body, unit, left);
                if (hit == null) {
                    Vec3 next = position.add(unit.scale(left));
                    path.add(new Segment(position, next)); position = next; left = 0;
                    break;
                }
                if (++contacts > 8) return new Result(position, unit, path, reflections, true);
                double travel = Math.max(0, hit.distance - CLEARANCE);
                if (travel > EPS) {
                    Vec3 next = position.add(unit.scale(travel));
                    path.add(new Segment(position, next)); position = next; left -= travel;
                }
                double rise = stepRise(level, position, unit, left, radius, height, maxStep);
                if (Double.isFinite(rise)) {
                    Vec3 next = position.add(0, rise, 0);
                    path.add(new Segment(position, next)); position = next;
                } else {
                    unit = reflect(unit, hit.normal);
                    reflections++;
                    // This clearance is visual/numerical only; account for it in the movement budget too.
                    double nudge = Math.min(left, CLEARANCE);
                    Vec3 next = position.add(unit.scale(nudge));
                    path.add(new Segment(position, next)); position = next; left -= nudge;
                }
            }
            if (maxStep > 0) {
                AABB atEnd = body(position, radius, height);
                AABB below = atEnd.expandTowards(0, -maxStep - CLEARANCE * 2, 0);
                if (available(level, below)) {
                    Hit ground = first(level, atEnd, new Vec3(0, -1, 0), maxStep + CLEARANCE * 2);
                    if (ground != null && ground.distance > CLEARANCE) {
                        Vec3 next = position.add(0, -Math.max(0, ground.distance - CLEARANCE), 0);
                        path.add(new Segment(position, next)); position = next;
                    }
                }
            }
            remaining -= section;
        }
        return new Result(position, unit, path, reflections, false);
    }

    public static Vec3 reflect(Vec3 direction, Vec3 normal) {
        return direction.subtract(normal.scale(2 * direction.dot(normal))).normalize();
    }

    public static AABB body(Vec3 point, double radius, double height) {
        return new AABB(point.x - radius, point.y, point.z - radius,
                point.x + radius, point.y + height, point.z + radius);
    }

    private static double stepRise(Level level, Vec3 position, Vec3 unit, double left,
                                   double radius, double height, double maxStep) {
        if (maxStep == 0) return Double.NaN;
        AABB atContact = body(position, radius, height);
        double probe = Math.min(left, CLEARANCE * 3);
        var candidates = new java.util.TreeSet<Double>();
        AABB query = atContact.expandTowards(unit.scale(probe)).expandTowards(0, maxStep, 0).inflate(EPS);
        // X/Z chunks have already been checked. Queries above the build height are empty; candidate bodies below
        // are still validated against the actual world bounds before any movement.
        for (var shape : level.getBlockCollisions(null, query)) for (var box : shape.toAabbs()) {
            double rise = box.maxY - position.y + CLEARANCE;
            if (rise > EPS && rise <= maxStep + CLEARANCE + EPS) candidates.add(rise);
        }
        for (double rise : candidates) {
            AABB raised = atContact.move(0, rise, 0);
            if (available(level, raised.expandTowards(unit.scale(probe)))
                    && first(level, atContact, new Vec3(0, 1, 0), rise) == null
                    && level.noBlockCollision(null, raised)
                    && first(level, raised, unit, probe) == null) return rise;
        }
        return Double.NaN;
    }

    @Nullable
    private static Hit first(Level level, AABB body, Vec3 direction, double length) {
        Hit nearest = null;
        for (var shape : level.getBlockCollisions(null, body.expandTowards(direction.scale(length)).inflate(EPS))) {
            for (AABB obstacle : shape.toAabbs()) {
                Hit hit = sweep(body, direction, length, obstacle);
                if (hit != null && (nearest == null || hit.distance < nearest.distance - EPS)) nearest = hit;
                else if (hit != null && nearest != null && Math.abs(hit.distance - nearest.distance) <= EPS
                        && hit.normal.dot(nearest.normal) < 0.99) {
                    // At a corner, reflect against the combined normal instead of jittering between two faces.
                    Vec3 normal = hit.normal.add(nearest.normal).normalize();
                    nearest = new Hit(nearest.distance, normal, nearest.obstacle.maxY >= hit.obstacle.maxY
                            ? nearest.obstacle : hit.obstacle);
                }
            }
        }
        return nearest;
    }

    /** Continuous AABB slab test. Surface tangency is safe; inward movement stops at distance zero. */
    @Nullable
    static Hit sweep(AABB body, Vec3 direction, double length, AABB obstacle) {
        double[] low = {obstacle.minX - body.maxX, obstacle.minY - body.maxY, obstacle.minZ - body.maxZ};
        double[] high = {obstacle.maxX - body.minX, obstacle.maxY - body.minY, obstacle.maxZ - body.minZ};
        double[] delta = {direction.x, direction.y, direction.z};
        double enter = Double.NEGATIVE_INFINITY, exit = Double.POSITIVE_INFINITY;
        Vec3 normal = Vec3.ZERO;
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(delta[axis]) < EPS) {
                if (low[axis] >= -EPS || high[axis] <= EPS) return null;
                continue;
            }
            double near = Math.min(low[axis] / delta[axis], high[axis] / delta[axis]);
            double far = Math.max(low[axis] / delta[axis], high[axis] / delta[axis]);
            Vec3 axisNormal = new Vec3(axis == 0 ? -Math.signum(delta[axis]) : 0,
                    axis == 1 ? -Math.signum(delta[axis]) : 0, axis == 2 ? -Math.signum(delta[axis]) : 0);
            if (near > enter + EPS) { enter = near; normal = axisNormal; }
            else if (Math.abs(near - enter) <= EPS) normal = normal.add(axisNormal).normalize();
            exit = Math.min(exit, far);
            if (enter >= exit) return null;
        }
        if (exit <= 0 || enter >= length || enter < -EPS || normal.lengthSqr() < EPS) return null;
        return new Hit(Math.max(0, enter), normal, obstacle);
    }

    private static boolean available(Level level, AABB box) {
        if (box.minY < level.getMinBuildHeight() || box.maxY >= level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(box)) return false;
        for (int x = Mth.floor(box.minX) >> 4; x <= Mth.floor(box.maxX) >> 4; x++)
            for (int z = Mth.floor(box.minZ) >> 4; z <= Mth.floor(box.maxZ) >> 4; z++)
                if (level.getChunkForCollisions(x, z) == null) return false;
        return true;
    }

    private static boolean finite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }
}
