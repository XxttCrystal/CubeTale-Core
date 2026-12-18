package com.xxttcrystal.cube_tale_magic_lib.spell.ai;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRelations;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/** One bounded spatial query shared by all rules of an enabled caster. Server-side, runtime-only. */
public record SpellAiPerception(List<LivingEntity> nearby, @Nullable Threat threat) {
    public record Threat(Projectile projectile, Vec3 point, double ticksToImpact) {}

    public static SpellAiPerception capture(LivingEntity caster, double radius, boolean projectiles) {
        var nearby = caster.level().getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(radius),
                entity -> entity != caster && entity.isAlive() && !entity.isSpectator() && caster.distanceToSqr(entity) <= radius * radius).stream()
                .sorted(Comparator.comparingDouble(caster::distanceToSqr)).limit(64).toList();
        Threat closest = null;
        if (projectiles) {
            for (var shot : caster.level().getEntitiesOfClass(Projectile.class, caster.getBoundingBox().inflate(radius))) {
                var owner = shot.getOwner();
                if (owner == caster || owner != null && !SpellRelations.canDamage(owner, caster)) continue;
                Vec3 motion = shot.getDeltaMovement();
                if (motion.lengthSqr() < 1e-8) continue;
                Vec3 from = shot.position(), end = from.add(motion.scale(10));
                var hit = caster.getBoundingBox().inflate(0.4).clip(from, end);
                if (hit.isEmpty() && !caster.getBoundingBox().inflate(0.4).contains(from)) continue;
                Vec3 point = hit.orElse(from);
                double ticks = from.distanceTo(point) / motion.length();
                if (closest == null || ticks < closest.ticksToImpact()) closest = new Threat(shot, point, ticks);
            }
        }
        return new SpellAiPerception(nearby, closest);
    }
}
