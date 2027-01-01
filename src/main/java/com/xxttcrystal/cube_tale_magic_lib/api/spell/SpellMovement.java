package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Shared, read-only body sweep for straight-line spell movement and its local destination preview. */
public final class SpellMovement {
    private static final double CONTACT_EPSILON = 1.0e-7;
    private static final double STOP_CLEARANCE = 1.0e-4;
    private static final double WORLD_LIMIT = 30_000_000;
    /** Query short sections so even long requested movements never scan a vast rectangle of blocks at once. */
    private static final double QUERY_LENGTH = 8;

    private SpellMovement() {}

    /** Feet positions on the resolved straight line; blocked means a surface or obstruction shortened the request. */
    public record Path(Vec3 start, Vec3 end, boolean blocked) {
        public double distance() { return start.distanceTo(end); }
    }

    /**
     * Sweeps the caster's complete current bounding box along {@code direction}, without moving the caster.
     * Direction is normalized; distance must be finite and nonnegative. Only block collision shapes stop the sweep,
     * so living targets along an attack path do not truncate it. There is no stepping, sliding, ground projection or
     * chunk loading. The full body stays within the world border, build height and already available full chunks.
     * Safe on either logical side; a local preview may be shorter where the client has fewer chunks available.
     */
    public static Path trace(LivingEntity caster, Vec3 direction, double maxDistance) {
        return trace((Entity) caster, direction, maxDistance);
    }

    /** Same collision sweep for a moving spell entity, including its own complete bounding box. */
    public static Path trace(Entity caster, Vec3 direction, double maxDistance) {
        Objects.requireNonNull(caster, "caster");
        Vec3 unit = unitDirection(direction, maxDistance);
        Vec3 start = caster.position();
        if (maxDistance == 0 || unit.equals(Vec3.ZERO)) return new Path(start, start, false);
        return sweep(caster, unit, maxDistance, null);
    }

    /** Shortens an already resolved sweep at the first blocking entity, using the same body and clearance. */
    public static Path stopBeforeEntities(LivingEntity caster, Path path, Predicate<Entity> blocks) {
        double distance = path.distance();
        if (distance <= CONTACT_EPSILON) return path;
        Vec3 delta = path.end().subtract(path.start());
        Vec3 unit = delta.scale(1 / distance);
        AABB body = caster.getBoundingBox().move(path.start().subtract(caster.position()));
        double clear = distance;
        for (var other : caster.level().getEntities(caster, body.expandTowards(delta), blocks)) {
            clear = firstHit(body, unit, clear, other.getBoundingBox());
        }
        if (clear >= distance) return path;
        return new Path(path.start(), path.start().add(unit.scale(Math.max(0, clear - STOP_CLEARANCE))), true);
    }

    public static Path traceStanding(LivingEntity caster, Vec3 direction, double maxDistance) {
        Vec3 unit = unitDirection(direction, maxDistance);
        Vec3 start = caster.position();
        if (maxDistance == 0 || unit.equals(Vec3.ZERO)) return new Path(start, start, false);
        return sweep(caster, unit, maxDistance, null, caster.getDimensions(Pose.STANDING).makeBoundingBox(start));
    }

    /** A local preview of a future body. Reuses the actual motion sweep without creating or moving an entity. */
    public static Path traceFrom(Entity context, Vec3 start, net.minecraft.world.entity.EntityDimensions dimensions,
                                 Vec3 direction, double maxDistance) {
        Vec3 unit = unitDirection(direction, maxDistance);
        if (maxDistance == 0 || unit.equals(Vec3.ZERO)) return new Path(start, start, false);
        return sweep(context, unit, maxDistance, null, dimensions.makeBoundingBox(start), start);
    }

    @Nullable
    public static Vec3 aimedGround(LivingEntity caster, Vec3 direction, double range) {
        Vec3 unit = unitDirection(direction, range);
        Vec3 eye = caster.getEyePosition();
        Level level = caster.level();
        EyeTrace trace = clipLoaded(caster, unit, range);
        BlockHitResult hit = trace.hit();
        if (hit != null) {
            Vec3 start = hit.getDirection() == Direction.UP ? hit.getLocation()
                    : hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(0.1));
            Vec3 point = groundBelow(caster, start, range * 2);
            return point != null && eye.distanceToSqr(point) <= range * range ? point : null;
        }
        double distance = trace.distance();
        int samples = Mth.ceil(distance * 4);
        for (int step = samples; step > 0; step--) {
            Vec3 candidate = eye.add(unit.scale(distance * step / samples));
            Vec3 point = groundBelow(caster, candidate, range * 2);
            if (point != null && eye.distanceToSqr(point) <= range * range) return point;
        }
        return null;
    }

    @Nullable
    public static Vec3 groundBelow(LivingEntity caster, Vec3 point, double maxDrop) {
        Level level = caster.level();
        if (!loaded(level, new AABB(point, point))) return null;
        Vec3 grounded = TargetSelector.fallingGroundPoint(level, point, maxDrop);
        return grounded != null && canStandAt(caster, grounded) ? grounded : null;
    }

    public static boolean canStandAt(LivingEntity caster, Vec3 point) {
        Level level = caster.level();
        AABB body = caster.getDimensions(Pose.STANDING).makeBoundingBox(point);
        return limitToBounds(body, Vec3.ZERO, 1, worldBounds(level)) > 0 && loaded(level, body)
                && TargetSelector.onGround(level, point) && level.noBlockCollision(caster, body);
    }

    /**
     * Straight-line movement with an optional aimed top-surface destination. The first collision-shape face hit
     * by the eye ray must face up. Its true height (including slabs and stair treads) becomes the feet height;
     * nearby positions on that same face are considered when the aimed point cannot fit or be reached safely.
     * The closest safe candidate to the hit is used, within the original maximum feet-to-feet distance.
     *
     * <p>The selected support may be entered only at the end of an upward approach, allowing the body to clear
     * the lip of a platform. Every other collision box, including higher parts of the same stair block, remains
     * solid throughout the sweep. There is no wall bypass, arbitrary stepping or chunk loading. If no reachable
     * top-surface destination fits, this falls back to the farthest safe straight-line endpoint. If the caster is
     * already touching the floor or ceiling and the requested direction points into that plane, the fallback also
     * tries the direction's horizontal projection so a failed landing cannot leave the caster at the departure point.
     * </p>
     */
    public static Path traceToSurface(LivingEntity caster, Vec3 direction, double maxDistance) {
        Objects.requireNonNull(caster, "caster");
        Vec3 unit = unitDirection(direction, maxDistance);
        if (maxDistance == 0 || unit.equals(Vec3.ZERO)) return trace(caster, direction, maxDistance);
        // Eye-ray length and actual feet displacement differ, especially when looking down at level ground.
        double eyeRange = Math.min(Double.MAX_VALUE, maxDistance + caster.getEyePosition().distanceTo(caster.position()));
        BlockHitResult hit = clipLoaded(caster, unit, eyeRange).hit();
        if (hit == null || hit.getDirection() != Direction.UP)
            return fallbackTrace(caster, unit, maxDistance);
        Vec3 start = caster.position();
        AABB body = caster.getBoundingBox();
        Level level = caster.level();
        var pos = hit.getBlockPos();
        List<AABB> supports = level.getBlockState(pos).getCollisionShape(level, pos,
                net.minecraft.world.phys.shapes.CollisionContext.of(caster)).toAabbs().stream()
                .map(box -> box.move(pos)).filter(box -> topContains(box, hit.getLocation())).toList();
        for (AABB support : supports) {
            AABB search = new AABB(support.minX + body.minX - start.x, support.maxY + STOP_CLEARANCE,
                    support.minZ + body.minZ - start.z, support.maxX + body.maxX - start.x,
                    support.maxY + STOP_CLEARANCE + body.getYsize(), support.maxZ + body.maxZ - start.z);
            List<AABB> obstacles = new ArrayList<>();
            for (var shape : level.getBlockCollisions(caster, search.inflate(CONTACT_EPSILON)))
                obstacles.addAll(shape.toAabbs());
            for (Vec3 candidate : surfaceCandidates(start, body, hit.getLocation(), support, obstacles)) {
                Vec3 delta = candidate.subtract(start);
                double distance = delta.length();
                if (distance > maxDistance || distance == 0) continue;
                Vec3 approach = delta.scale(1 / distance);
                AABB destination = body.move(delta);
                if (limitToBounds(destination, Vec3.ZERO, 1, worldBounds(level)) == 0
                        || !loaded(level, destination)) continue;
                boolean fits = true;
                for (AABB obstacle : obstacles) {
                    if (destination.intersects(obstacle)) { fits = false; break; }
                }
                if (!fits) continue;
                Path path = sweep(caster, approach, distance,
                        terminalSupport(body, delta, support) ? support : null);
                if (path.end().distanceToSqr(candidate) <= CONTACT_EPSILON * CONTACT_EPSILON)
                    return new Path(start, candidate, distance < maxDistance);
            }
        }
        return fallbackTrace(caster, unit, maxDistance);
    }

    /**
     * Resolves the ordinary straight-line fallback and avoids a zero-length result caused only by starting in
     * contact with a horizontal support while looking slightly into that support. The horizontal retry is still a
     * complete-body sweep, so walls, ceilings, unloaded chunks and world bounds remain solid.
     */
    private static Path fallbackTrace(LivingEntity caster, Vec3 unit, double maxDistance) {
        Path direct = sweep(caster, unit, maxDistance, null);
        if (direct.distance() > CONTACT_EPSILON || maxDistance == 0
                || Math.abs(unit.y) <= CONTACT_EPSILON) return direct;

        Vec3 horizontal = new Vec3(unit.x, 0, unit.z);
        if (horizontal.lengthSqr() <= CONTACT_EPSILON * CONTACT_EPSILON) return direct;
        Path planar = sweep(caster, horizontal.normalize(), maxDistance, null);
        return planar.distance() > direct.distance() ? planar : direct;
    }

    private static Path sweep(Entity caster, Vec3 unit, double maxDistance, @Nullable AABB support) {
        return sweep(caster, unit, maxDistance, support, caster.getBoundingBox());
    }

    private static Path sweep(Entity caster, Vec3 unit, double maxDistance, @Nullable AABB support, AABB body) {
        return sweep(caster, unit, maxDistance, support, body, caster.position());
    }

    private static Path sweep(Entity caster, Vec3 unit, double maxDistance, @Nullable AABB support, AABB body, Vec3 start) {
        Level level = caster.level();
        double permitted = limitToBounds(body, unit, maxDistance, worldBounds(level));
        double travelled = 0;
        while (travelled < permitted) {
            double length = Math.min(QUERY_LENGTH, permitted - travelled);
            AABB sectionBody = body.move(unit.scale(travelled));
            AABB swept = sectionBody.expandTowards(unit.scale(length));
            // Check availability before reading collision shapes. Missing chunks are solid barriers, not air.
            int minX = Mth.floor(swept.minX + CONTACT_EPSILON) >> 4;
            int maxX = Mth.floor(swept.maxX - CONTACT_EPSILON) >> 4;
            int minZ = Mth.floor(swept.minZ + CONTACT_EPSILON) >> 4;
            int maxZ = Mth.floor(swept.maxZ - CONTACT_EPSILON) >> 4;
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (level.getChunkForCollisions(x, z) != null) continue;
                    AABB unloaded = new AABB((double) x * 16, level.getMinBuildHeight(), (double) z * 16,
                            (double) (x + 1) * 16, level.getMaxBuildHeight(), (double) (z + 1) * 16);
                    length = Math.min(length, firstHit(sectionBody, unit, length, unloaded));
                }
            }
            if (length > 0) {
                AABB collisionQuery = sectionBody.expandTowards(unit.scale(length)).inflate(CONTACT_EPSILON);
                for (var shape : level.getBlockCollisions(caster, collisionQuery)) {
                    for (AABB obstacle : shape.toAabbs()) {
                        if (obstacle.equals(support)) continue;
                        length = Math.min(length, firstHit(sectionBody, unit, length, obstacle));
                    }
                }
            }
            double section = Math.min(QUERY_LENGTH, permitted - travelled);
            travelled += length;
            if (length < section) {
                permitted = travelled;
                break;
            }
        }
        boolean blocked = permitted < maxDistance;
        double distance = blocked ? Math.max(0, permitted - STOP_CLEARANCE) : permitted;
        return new Path(start, start.add(unit.scale(distance)), blocked);
    }

    private record EyeTrace(@Nullable BlockHitResult hit, double distance) {}

    /** First collider or the length of the unobstructed, already loaded part of the eye ray. */
    private static EyeTrace clipLoaded(LivingEntity caster, Vec3 unit, double maxDistance) {
        Level level = caster.level();
        Vec3 eye = caster.getEyePosition();
        AABB ray = new AABB(eye, eye);
        double permitted = limitToBounds(ray, unit, maxDistance, worldBounds(level));
        for (double travelled = 0; travelled < permitted; ) {
            double section = Math.min(QUERY_LENGTH, permitted - travelled);
            Vec3 from = eye.add(unit.scale(travelled));
            AABB point = new AABB(from, from);
            AABB swept = point.expandTowards(unit.scale(section));
            double length = section;
            for (int x = Mth.floor(swept.minX) >> 4; x <= Mth.floor(swept.maxX) >> 4; x++) {
                for (int z = Mth.floor(swept.minZ) >> 4; z <= Mth.floor(swept.maxZ) >> 4; z++) {
                    if (level.getChunkForCollisions(x, z) != null) continue;
                    AABB missing = new AABB((double) x * 16, level.getMinBuildHeight(), (double) z * 16,
                            (double) (x + 1) * 16, level.getMaxBuildHeight(), (double) (z + 1) * 16);
                    length = Math.min(length, firstHit(point, unit, length, missing.inflate(CONTACT_EPSILON)));
                }
            }
            if (length < section) length = Math.max(0, length - STOP_CLEARANCE);
            if (length == 0 || !loaded(level, point)) return new EyeTrace(null, travelled);
            Vec3 to = from.add(unit.scale(length));
            BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, caster));
            if (hit.getType() == HitResult.Type.BLOCK) return new EyeTrace(hit, eye.distanceTo(hit.getLocation()));
            travelled += length;
            if (length < section) return new EyeTrace(null, travelled);
        }
        return new EyeTrace(null, permitted);
    }

    /** Candidate coordinates are exact hit first, then the nearest body-clearance boundaries on the same face. */
    static List<Vec3> surfaceCandidates(Vec3 start, AABB body, Vec3 hit, AABB support, List<AABB> obstacles) {
        var xs = new LinkedHashSet<Double>();
        var zs = new LinkedHashSet<Double>();
        xs.add(hit.x); zs.add(hit.z);
        xs.add(support.minX + STOP_CLEARANCE); xs.add(support.maxX - STOP_CLEARANCE);
        zs.add(support.minZ + STOP_CLEARANCE); zs.add(support.maxZ - STOP_CLEARANCE);
        for (AABB obstacle : obstacles) {
            if (obstacle.maxY <= support.maxY + CONTACT_EPSILON) continue;
            xs.add(obstacle.minX - (body.maxX - start.x) - STOP_CLEARANCE);
            xs.add(obstacle.maxX - (body.minX - start.x) + STOP_CLEARANCE);
            zs.add(obstacle.minZ - (body.maxZ - start.z) - STOP_CLEARANCE);
            zs.add(obstacle.maxZ - (body.minZ - start.z) + STOP_CLEARANCE);
        }
        List<Vec3> result = new ArrayList<>();
        for (double x : xs) for (double z : zs) {
            Vec3 point = new Vec3(x, support.maxY, z);
            if (topContains(support, point)) result.add(point.add(0, STOP_CLEARANCE, 0));
        }
        result.sort(Comparator.comparingDouble(point -> point.distanceToSqr(hit)));
        return result;
    }

    /** Only the one selected support can be entered while rising onto its top; other shape boxes remain solid. */
    static boolean terminalSupport(AABB body, Vec3 delta, AABB support) {
        AABB end = body.move(delta);
        return delta.y > 0 && !body.intersects(support)
                && end.minY >= support.maxY - CONTACT_EPSILON
                && end.minY <= support.maxY + STOP_CLEARANCE + CONTACT_EPSILON
                && end.maxX > support.minX && end.minX < support.maxX
                && end.maxZ > support.minZ && end.minZ < support.maxZ;
    }

    private static boolean topContains(AABB box, Vec3 point) {
        return Math.abs(point.y - box.maxY) <= CONTACT_EPSILON
                && point.x >= box.minX - CONTACT_EPSILON && point.x <= box.maxX + CONTACT_EPSILON
                && point.z >= box.minZ - CONTACT_EPSILON && point.z <= box.maxZ + CONTACT_EPSILON;
    }

    private static boolean loaded(Level level, AABB box) {
        for (int x = Mth.floor(box.minX) >> 4; x <= Mth.floor(box.maxX) >> 4; x++)
            for (int z = Mth.floor(box.minZ) >> 4; z <= Mth.floor(box.maxZ) >> 4; z++)
                if (level.getChunkForCollisions(x, z) == null) return false;
        return true;
    }

    private static AABB worldBounds(Level level) {
        var border = level.getWorldBorder();
        return new AABB(Math.max(-WORLD_LIMIT, border.getMinX()), level.getMinBuildHeight(),
                Math.max(-WORLD_LIMIT, border.getMinZ()), Math.min(WORLD_LIMIT, border.getMaxX()),
                level.getMaxBuildHeight(), Math.min(WORLD_LIMIT, border.getMaxZ()));
    }

    private static Vec3 unitDirection(Vec3 direction, double maxDistance) {
        Objects.requireNonNull(direction, "direction");
        if (!Double.isFinite(maxDistance) || maxDistance < 0 || !finite(direction))
            throw new IllegalArgumentException("finite direction and nonnegative finite distance required");
        double largest = Math.max(Math.abs(direction.x), Math.max(Math.abs(direction.y), Math.abs(direction.z)));
        if (largest == 0) return Vec3.ZERO;
        // Scaling first also normalizes finite vectors whose unscaled squared length would overflow.
        return new Vec3(direction.x / largest, direction.y / largest, direction.z / largest).normalize();
    }

    /** Exact continuous AABB sweep, expressed in distance along a unit direction; package-visible for focused checks. */
    static double firstHit(AABB body, Vec3 unit, double maxDistance, AABB obstacle) {
        AABB box = body;
        double[] low = {obstacle.minX - box.maxX, obstacle.minY - box.maxY, obstacle.minZ - box.maxZ};
        double[] high = {obstacle.maxX - box.minX, obstacle.maxY - box.minY, obstacle.maxZ - box.minZ};
        double[] direction = {unit.x, unit.y, unit.z};
        double enter = Double.NEGATIVE_INFINITY, exit = Double.POSITIVE_INFINITY;
        for (int axis = 0; axis < 3; axis++) {
            if (direction[axis] == 0) {
                // Parallel surface contact is safe; inward movement is still stopped at distance zero.
                if (low[axis] >= -CONTACT_EPSILON || high[axis] <= CONTACT_EPSILON) return maxDistance;
                continue;
            }
            double a = low[axis] / direction[axis], b = high[axis] / direction[axis];
            enter = Math.max(enter, Math.min(a, b));
            exit = Math.min(exit, Math.max(a, b));
            if (enter >= exit) return maxDistance;
        }
        if (exit <= 0 || enter >= maxDistance) return maxDistance;
        return Math.max(0, enter);
    }

    /** Maximum distance for which every part of the body stays inside the supplied bounds. */
    static double limitToBounds(AABB box, Vec3 unit, double maxDistance, AABB bounds) {
        if (box.minX < bounds.minX - CONTACT_EPSILON || box.minY < bounds.minY - CONTACT_EPSILON
                || box.minZ < bounds.minZ - CONTACT_EPSILON || box.maxX > bounds.maxX + CONTACT_EPSILON
                || box.maxY > bounds.maxY + CONTACT_EPSILON || box.maxZ > bounds.maxZ + CONTACT_EPSILON) return 0;
        double result = maxDistance;
        if (unit.x > 0) result = Math.min(result, (bounds.maxX - box.maxX) / unit.x);
        else if (unit.x < 0) result = Math.min(result, (bounds.minX - box.minX) / unit.x);
        if (unit.y > 0) result = Math.min(result, (bounds.maxY - box.maxY) / unit.y);
        else if (unit.y < 0) result = Math.min(result, (bounds.minY - box.minY) / unit.y);
        if (unit.z > 0) result = Math.min(result, (bounds.maxZ - box.maxZ) / unit.z);
        else if (unit.z < 0) result = Math.min(result, (bounds.minZ - box.minZ) / unit.z);
        return Math.max(0, result);
    }

    private static boolean finite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }
}
