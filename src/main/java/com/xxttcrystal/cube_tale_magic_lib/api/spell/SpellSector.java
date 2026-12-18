package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Exact intersection between an upright circular sector and an axis-aligned hitbox. */
public final class SpellSector {
    private SpellSector() {}

    public static boolean intersects(Vec3 origin, Vec3 forward, double radius, double halfAngleDegrees,
                                     double halfHeight, AABB box) {
        if (box.maxY < origin.y - halfHeight || box.minY > origin.y + halfHeight) return false;
        double minX = box.minX - origin.x, maxX = box.maxX - origin.x;
        double minZ = box.minZ - origin.z, maxZ = box.maxZ - origin.z;
        if (minX <= 0 && maxX >= 0 && minZ <= 0 && maxZ >= 0) return true;
        double radians = Math.toRadians(halfAngleDegrees);
        double sin = Math.sin(radians), cos = Math.cos(radians);
        List<Vec3> polygon = List.of(new Vec3(minX, 0, minZ), new Vec3(maxX, 0, minZ),
                new Vec3(maxX, 0, maxZ), new Vec3(minX, 0, maxZ));
        Vec3 normal = new Vec3(-forward.z, 0, forward.x);
        polygon = clip(polygon, forward.scale(sin).add(normal.scale(cos)));
        polygon = clip(polygon, forward.scale(sin).subtract(normal.scale(cos)));
        // Outside the rectangle, the closest point on the clipped polygon is on one of its edges.
        for (int i = 0; i < polygon.size(); i++) {
            Vec3 start = polygon.get(i);
            Vec3 edge = polygon.get((i + 1) % polygon.size()).subtract(start);
            double length = edge.lengthSqr();
            double along = length == 0 ? 0 : Math.clamp(-start.dot(edge) / length, 0, 1);
            if (start.add(edge.scale(along)).lengthSqr() <= radius * radius + 1e-9) return true;
        }
        return false;
    }

    private static List<Vec3> clip(List<Vec3> polygon, Vec3 normal) {
        List<Vec3> clipped = new ArrayList<>();
        for (int i = 0; i < polygon.size(); i++) {
            Vec3 start = polygon.get(i), end = polygon.get((i + 1) % polygon.size());
            double a = normal.dot(start), b = normal.dot(end);
            if (a >= -1e-9) clipped.add(start);
            if ((a >= -1e-9) != (b >= -1e-9))
                clipped.add(start.lerp(end, Math.clamp(a / (a - b), 0, 1)));
        }
        return clipped;
    }
}
