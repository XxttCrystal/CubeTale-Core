package com.xxttcrystal.cube_tale_magic_lib.api.spell.domain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class GroundRipple {
    private static final int MAX_CELLS = 4096;
    public record Cell(BlockPos block, double top) {}
    private final Map<Long, List<Cell>> columns = new HashMap<>();
    private final List<Cell> cells;
    private final Vec3 center;
    private final int radius, interval;
    private final double bottom, ceiling;

    private GroundRipple(Vec3 center, int radius, int interval, List<Cell> cells) {
        if (radius < 1 || radius > 24 || interval < 4 || interval > 200 || cells.isEmpty() || cells.size() > MAX_CELLS)
            throw new IllegalArgumentException("Invalid ground ripple");
        this.center = center;
        this.radius = radius;
        this.interval = interval;
        this.cells = List.copyOf(cells);
        double low = center.y, high = center.y;
        for (Cell cell : cells) {
            columns.computeIfAbsent(column(cell.block.getX(), cell.block.getZ()), ignored -> new ArrayList<>()).add(cell);
            low = Math.min(low, cell.top); high = Math.max(high, cell.top);
        }
        columns.replaceAll((key, value) -> List.copyOf(value));
        bottom = low - 0.12; ceiling = high + 0.35;
    }

    public Vec3 center() { return center; }
    public int radius() { return radius; }
    public int interval() { return interval; }
    public List<Cell> cells() { return cells; }
    public List<Cell> columnAt(double worldX, double worldZ) {
        return columns.getOrDefault(column(Mth.floor(worldX), Mth.floor(worldZ)), List.of());
    }
    public double bottom() { return bottom; }
    public double height() { return ceiling - bottom; }
    private static long column(int blockX, int blockZ) { return (long)blockX << 32 | Integer.toUnsignedLong(blockZ); }

    public boolean touches(LivingEntity entity) {
        if (!entity.onGround() || entity.isPassenger() || entity.isFallFlying() || entity.isSpectator()
                || entity instanceof net.minecraft.world.entity.player.Player player && player.getAbilities().flying) return false;
        AABB feet = entity.getBoundingBox();
        for (int blockX = Mth.floor(feet.minX); blockX <= Mth.floor(feet.maxX); blockX++) {
            for (int blockZ = Mth.floor(feet.minZ); blockZ <= Mth.floor(feet.maxZ); blockZ++) {
                double dx = Math.clamp(center.x, Math.max(feet.minX, blockX), Math.min(feet.maxX, blockX + 1)) - center.x;
                double dz = Math.clamp(center.z, Math.max(feet.minZ, blockZ), Math.min(feet.maxZ, blockZ + 1)) - center.z;
                if (dx * dx + dz * dz > radius * radius) continue;
                var surfaces = columns.get(column(blockX, blockZ));
                if (surfaces == null) continue;
                for (Cell cell : surfaces) if (Math.abs(cell.top - feet.minY) < 0.12 && entity.level().hasChunkAt(cell.block)
                        && entity.level().getBlockState(cell.block).getCollisionShape(entity.level(), cell.block)
                        .toAabbs().stream().anyMatch(box -> box.move(cell.block).intersects(feet.minX, feet.minY - 0.1, feet.minZ,
                                feet.maxX, feet.minY + 0.01, feet.maxZ))) return true;
            }
        }
        return false;
    }

    public static boolean canStart(Level level, Vec3 center) {
        return surface(level, Mth.floor(center.x), Mth.floor(center.z), center.y, center.x, center.z, 0.07) != null;
    }

    @Nullable public static GroundRipple trace(Level level, Vec3 center, int radius, int interval) {
        var first = surface(level, Mth.floor(center.x), Mth.floor(center.z), center.y, center.x, center.z, 0.07);
        if (first == null) return null;
        var queue = new ArrayDeque<Cell>();
        var visited = new java.util.LinkedHashSet<Cell>();
        visited.add(first); queue.add(first);
        while (!queue.isEmpty() && visited.size() < MAX_CELLS) {
            var current = queue.removeFirst();
            for (var direction : Direction.Plane.HORIZONTAL) {
                var next = current.block.relative(direction);
                int blockX = next.getX(), blockZ = next.getZ();
                double dx = Math.clamp(center.x, blockX, blockX + 1) - center.x;
                double dz = Math.clamp(center.z, blockZ, blockZ + 1) - center.z;
                if (dx * dx + dz * dz > radius * radius || visited.size() >= MAX_CELLS) continue;
                var step = surface(level, blockX, blockZ, current.top, blockX + 0.5, blockZ + 0.5, 1.00001);
                if (step != null && visited.add(step)) queue.addLast(step);
            }
        }
        return new GroundRipple(center, radius, interval, List.copyOf(visited));
    }

    @Nullable private static Cell surface(Level level, int blockX, int blockZ, double previous, double sampleX, double sampleZ, double reach) {
        Cell best = null;
        double distance = reach + 1e-6;
        for (int blockY = Mth.floor(previous - reach - 1); blockY <= Mth.floor(previous + reach); blockY++) {
            var block = new BlockPos(blockX, blockY, blockZ);
            if (!level.hasChunkAt(block) || !level.getWorldBorder().isWithinBounds(block)) continue;
            for (var box : level.getBlockState(block).getCollisionShape(level, block).toAabbs()) {
                double top = blockY + box.maxY, delta = Math.abs(top - previous);
                if (delta > reach || delta >= distance || sampleX < blockX + box.minX || sampleX > blockX + box.maxX
                        || sampleZ < blockZ + box.minZ || sampleZ > blockZ + box.maxZ) continue;
                var above = new AABB(sampleX - 0.01, top + 0.005, sampleZ - 0.01, sampleX + 0.01, top + 0.42, sampleZ + 0.01);
                if (level.getBlockCollisions(null, above).iterator().hasNext()) continue;
                best = new Cell(block, top); distance = delta;
            }
        }
        return best;
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putDouble("X", center.x); tag.putDouble("Y", center.y); tag.putDouble("Z", center.z);
        tag.putInt("Radius", radius); tag.putInt("Interval", interval);
        long[] blocks = new long[cells.size()], tops = new long[cells.size()];
        for (int index = 0; index < cells.size(); index++) {
            blocks[index] = cells.get(index).block.asLong(); tops[index] = Double.doubleToLongBits(cells.get(index).top);
        }
        tag.putLongArray("Blocks", blocks); tag.putLongArray("Tops", tops);
        return tag;
    }
    public static GroundRipple load(CompoundTag tag) {
        var blocks = tag.getLongArray("Blocks"); var tops = tag.getLongArray("Tops");
        if (blocks.length != tops.length || blocks.length > MAX_CELLS) throw new IllegalArgumentException("Invalid surface list");
        var cells = new ArrayList<Cell>(blocks.length);
        for (int index = 0; index < blocks.length; index++) cells.add(new Cell(BlockPos.of(blocks[index]), Double.longBitsToDouble(tops[index])));
        return new GroundRipple(new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z")), tag.getInt("Radius"), tag.getInt("Interval"), cells);
    }
}
