package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Shared immutable geometry for a domain, its indicator and its boundary. Anchor is the bottom centre. */
public record SpellVolume(Shape shape, double width, double depth, double height) {
    public enum Shape { BOX, CYLINDER }

    public SpellVolume {
        java.util.Objects.requireNonNull(shape, "shape");
        if (!positive(width) || !positive(depth) || !positive(height))
            throw new IllegalArgumentException("Volume dimensions must be finite and positive");
        if (shape == Shape.CYLINDER && width != depth)
            throw new IllegalArgumentException("Cylinder diameters must match");
    }

    private static boolean positive(double value) { return Double.isFinite(value) && value > 0; }

    public static SpellVolume box(double width, double depth, double height) {
        return new SpellVolume(Shape.BOX, width, depth, height);
    }

    public static SpellVolume cylinder(double radius, double height) {
        return new SpellVolume(Shape.CYLINDER, radius * 2, radius * 2, height);
    }

    public double radius() { return width / 2; }

    public AABB bounds(Vec3 bottomCentre) {
        return new AABB(bottomCentre.x - width / 2, bottomCentre.y, bottomCentre.z - depth / 2,
                bottomCentre.x + width / 2, bottomCentre.y + height, bottomCentre.z + depth / 2);
    }

    /** Includes touching faces. A tall mob intersecting the top/bottom also belongs to the volume. */
    public boolean intersects(Vec3 bottomCentre, AABB box) {
        AABB bounds = bounds(bottomCentre);
        if (box.maxY < bounds.minY || box.minY > bounds.maxY
                || box.maxX < bounds.minX || box.minX > bounds.maxX
                || box.maxZ < bounds.minZ || box.minZ > bounds.maxZ) return false;
        if (shape == Shape.BOX) return true;
        double dx = Math.clamp(bottomCentre.x, box.minX, box.maxX) - bottomCentre.x;
        double dz = Math.clamp(bottomCentre.z, box.minZ, box.maxZ) - bottomCentre.z;
        return dx * dx + dz * dz <= radius() * radius();
    }

    public double perimeter() { return shape == Shape.BOX ? 2 * (width + depth) : Math.PI * width; }

    /** Position and forward tangent at a wrapped distance along the bottom perimeter. */
    public BoundaryPoint boundary(double distance) {
        if (!Double.isFinite(distance)) throw new IllegalArgumentException("Nonfinite boundary distance");
        double length = perimeter();
        double s = distance - Math.floor(distance / length) * length;
        if (shape == Shape.CYLINDER) {
            double angle = s / radius();
            return new BoundaryPoint(new Vec3(Math.cos(angle) * radius(), 0, Math.sin(angle) * radius()),
                    new Vec3(-Math.sin(angle), 0, Math.cos(angle)));
        }
        double halfW = width / 2, halfD = depth / 2;
        if (s < width) return new BoundaryPoint(new Vec3(-halfW + s, 0, -halfD), new Vec3(1, 0, 0));
        s -= width;
        if (s < depth) return new BoundaryPoint(new Vec3(halfW, 0, -halfD + s), new Vec3(0, 0, 1));
        s -= depth;
        if (s < width) return new BoundaryPoint(new Vec3(halfW - s, 0, halfD), new Vec3(-1, 0, 0));
        return new BoundaryPoint(new Vec3(-halfW, 0, halfD - (s - width)), new Vec3(0, 0, -1));
    }

    public record BoundaryPoint(Vec3 offset, Vec3 tangent) {}

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Shape", shape.name());
        tag.putDouble("Width", width);
        tag.putDouble("Depth", depth);
        tag.putDouble("Height", height);
        return tag;
    }

    public static SpellVolume load(CompoundTag tag) {
        return new SpellVolume(Shape.valueOf(tag.getString("Shape")), tag.getDouble("Width"),
                tag.getDouble("Depth"), tag.getDouble("Height"));
    }
}
