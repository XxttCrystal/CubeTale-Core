package com.xxttcrystal.cube_tale_magic_lib.spell.ai;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Conservative ground destinations for the built-in movement templates; custom selectors can support flight. */
public final class SpellAiPositions {
    private SpellAiPositions() {}

    public static Optional<Vec3> approach(LivingEntity caster, LivingEntity target, double distance) {
        Vec3 delta = target.position().subtract(caster.position()).multiply(1, 0, 1);
        if (delta.lengthSqr() < 1e-6) return Optional.empty();
        return safe(caster, caster.position().add(delta.normalize().scale(Math.min(distance, Math.max(0, delta.length() - 2)))));
    }

    public static Optional<Vec3> evade(LivingEntity caster, Vec3 threatDirection, double distance) {
        Vec3 forward = threatDirection.multiply(1, 0, 1);
        if (forward.lengthSqr() < 1e-6) forward = caster.getViewVector(1).multiply(1, 0, 1);
        if (forward.lengthSqr() < 1e-6) forward = new Vec3(0, 0, 1);
        Vec3 side = new Vec3(-forward.z, 0, forward.x).normalize().scale(distance);
        if (caster.getRandom().nextBoolean()) side = side.scale(-1);
        var first = safe(caster, caster.position().add(side));
        return first.isPresent() ? first : safe(caster, caster.position().subtract(side));
    }

    public static Optional<Vec3> safe(LivingEntity caster, Vec3 destination) {
        for (int offset : new int[] {0, 1, -1}) {
            Vec3 point = destination.add(0, offset, 0);
            BlockPos feet = BlockPos.containing(point), below = feet.below();
            var box = caster.getBoundingBox().move(point.subtract(caster.position()));
            if (!caster.level().getWorldBorder().isWithinBounds(box)
                    || !caster.level().hasChunksAt(BlockPos.containing(box.minX, box.minY - 1, box.minZ),
                            BlockPos.containing(box.maxX, box.maxY, box.maxZ))) continue;
            var floor = caster.level().getBlockState(below);
            var feetState = caster.level().getBlockState(feet);
            if (!floor.isSolidRender(caster.level(), below) || floor.is(Blocks.MAGMA_BLOCK) || floor.is(Blocks.CACTUS)
                    || feetState.is(BlockTags.FIRE) || feetState.is(Blocks.CACTUS) || feetState.is(Blocks.SWEET_BERRY_BUSH)
                    || feetState.is(Blocks.POWDER_SNOW) || !feetState.getFluidState().isEmpty()) continue;
            if (caster.level().noCollision(caster, box)) return Optional.of(point);
        }
        return Optional.empty();
    }
}
