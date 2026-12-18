package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Server-side executor. An external Brain can translate orders into its own navigation memories. */
public interface SpellAiMovementController {
    enum Mode { APPROACH, RETREAT, FIND_SIGHT, STRAFE, HOLD }
    enum Result { MOVING, HOLDING, BLOCKED }
    record Order(Mode mode, LivingEntity target, double minDistance, double maxDistance, double speed, @Nullable Vec3 lookAt) {}
    @FunctionalInterface interface Factory { SpellAiMovementController create(LivingEntity caster); }

    Result apply(Order order);
    void stop();
}
