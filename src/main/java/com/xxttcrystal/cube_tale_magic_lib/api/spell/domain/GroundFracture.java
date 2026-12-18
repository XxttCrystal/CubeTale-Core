package com.xxttcrystal.cube_tale_magic_lib.api.spell.domain;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public record GroundFracture(Vec3 forward, double halfLength, double halfWidth, List<Tile> tiles) {
    public record Tile(Vec3 center, int lane, int row) {}

    public GroundFracture {
        tiles = List.copyOf(tiles);
        if (tiles.isEmpty() || tiles.size() > 192 || !Double.isFinite(halfLength) || !Double.isFinite(halfWidth)
                || halfLength <= 0 || halfWidth <= 0 || Math.abs(forward.y) > 1e-6 || !(Math.abs(forward.lengthSqr() - 1) < 1e-5))
            throw new IllegalArgumentException("Invalid ground fracture");
    }

    public Vec3 side() { return new Vec3(forward.z, 0, -forward.x); }

    public AABB bounds() {
        Vec3 first = tiles.getFirst().center();
        AABB bounds = new AABB(first, first);
        for (Tile tile : tiles) bounds = bounds.minmax(new AABB(tile.center(), tile.center()));
        return bounds.inflate(Math.abs(forward.x) * halfLength + Math.abs(forward.z) * halfWidth, 0.14,
                Math.abs(forward.z) * halfLength + Math.abs(forward.x) * halfWidth);
    }

    public boolean touches(AABB box) {
        double extentX = box.getXsize() / 2, extentZ = box.getZsize() / 2;
        Vec3 midpoint = box.getCenter(), across = side();
        for (Tile tile : tiles) {
            Vec3 center = tile.center();
            if (Math.abs(box.minY - center.y) > 0.13) continue;
            Vec3 delta = midpoint.subtract(center);
            if (Math.abs(delta.x) <= extentX + Math.abs(forward.x) * halfLength + Math.abs(across.x) * halfWidth
                    && Math.abs(delta.z) <= extentZ + Math.abs(forward.z) * halfLength + Math.abs(across.z) * halfWidth
                    && Math.abs(delta.dot(forward)) <= halfLength + extentX * Math.abs(forward.x) + extentZ * Math.abs(forward.z)
                    && Math.abs(delta.dot(across)) <= halfWidth + extentX * Math.abs(across.x) + extentZ * Math.abs(across.z)) return true;
        }
        return false;
    }

    public static boolean grounded(LivingEntity entity) {
        if (!entity.onGround() || entity.isPassenger() || entity.isFallFlying()
                || entity instanceof net.minecraft.world.entity.player.Player player && player.getAbilities().flying) return false;
        var feet = entity.getBoundingBox();
        return entity.level().getBlockCollisions(entity, new AABB(feet.minX + 0.001, feet.minY - 0.06, feet.minZ + 0.001,
                feet.maxX - 0.001, feet.minY + 0.001, feet.maxZ - 0.001)).iterator().hasNext();
    }

    public static GroundFracture trace(LivingEntity caster, Vec3 direction, double length, double width) {
        if (!(length > 0 && length <= 32 && width > 0 && width <= 4)) throw new IllegalArgumentException("Invalid fracture size");
        Vec3 forward = new Vec3(direction.x, 0, direction.z).normalize();
        if (forward.lengthSqr() < 0.9) forward = Vec3.directionFromRotation(0, caster.getYRot());
        Vec3 side = new Vec3(forward.z, 0, -forward.x);
        int rows = (int)Math.ceil(length * 2);
        double stride = length / rows, laneWidth = width / 3;
        double[] heights = {caster.getY(), caster.getY(), caster.getY()};
        List<Tile> tiles = new ArrayList<>();
        for (int row = 0; row < rows; row++) {
            Vec3 center = caster.position().add(forward.scale((row + 0.5) * stride));
            for (int index : new int[]{1, 0, 2}) {
                if (!Double.isFinite(heights[index])) continue;
                Vec3 point = center.add(side.scale((index - 1) * laneWidth));
                heights[index] = surface(caster, point, heights[index]);
                if (!Double.isFinite(heights[index])) {
                    if (index == 1) return tiles.isEmpty() ? null : new GroundFracture(forward, stride / 2, laneWidth / 2, tiles);
                    continue;
                }
                tiles.add(new Tile(new Vec3(point.x, heights[index], point.z), index - 1, row));
            }
        }
        return new GroundFracture(forward, stride / 2, laneWidth / 2, tiles);
    }

    private static double surface(LivingEntity caster, Vec3 point, double previous) {
        Level level = caster.level();
        BlockPos column = BlockPos.containing(point);
        if (!level.hasChunkAt(column) || !level.getWorldBorder().isWithinBounds(column)) return Double.NaN;
        Vec3 top = new Vec3(point.x, previous + 1.04, point.z);
        var hit = level.clip(new ClipContext(top, top.add(0, -2.08, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        if (hit.getType() == HitResult.Type.MISS || hit.isInside() || hit.getDirection() != net.minecraft.core.Direction.UP) return Double.NaN;
        double floor = hit.getLocation().y;
        if (Math.abs(floor - previous) > 1.0001) return Double.NaN;
        var clearance = new AABB(point.x - 0.025, floor + 0.005, point.z - 0.025, point.x + 0.025, floor + 0.35, point.z + 0.025);
        return level.getBlockCollisions(caster, clearance).iterator().hasNext() ? Double.NaN : floor;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("Dx", forward.x); tag.putDouble("Dz", forward.z);
        tag.putDouble("HalfLength", halfLength); tag.putDouble("HalfWidth", halfWidth);
        ListTag list = new ListTag();
        for (Tile tile : tiles) {
            CompoundTag item = new CompoundTag();
            item.putDouble("X", tile.center.x); item.putDouble("Y", tile.center.y); item.putDouble("Z", tile.center.z);
            item.putInt("Lane", tile.lane); item.putInt("Row", tile.row); list.add(item);
        }
        tag.put("Tiles", list); return tag;
    }

    public static GroundFracture load(CompoundTag tag) {
        var list = tag.getList("Tiles", Tag.TAG_COMPOUND);
        if (list.size() > 192) throw new IllegalArgumentException("Fracture too long");
        List<Tile> tiles = new ArrayList<>();
        for (int index = 0; index < list.size(); index++) {
            var item = list.getCompound(index);
            tiles.add(new Tile(new Vec3(item.getDouble("X"), item.getDouble("Y"), item.getDouble("Z")), item.getInt("Lane"), item.getInt("Row")));
        }
        return new GroundFracture(new Vec3(tag.getDouble("Dx"), 0, tag.getDouble("Dz")), tag.getDouble("HalfLength"), tag.getDouble("HalfWidth"), tiles);
    }
}
