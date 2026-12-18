package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;

/** Result and ownership token for a single cast or the entire lifetime of a chain. */
public record CastControl(CastResult result, @Nullable UUID casterId, @Nullable UUID sessionId) {
    public boolean succeeded() { return result.succeeded(); }

    public boolean isActive(LivingEntity caster) {
        return owns(caster) && com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline.sessionActive(caster, sessionId);
    }

    public boolean release(LivingEntity caster) {
        return owns(caster) && com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline.release(caster, sessionId);
    }

    public boolean cancel(LivingEntity caster) {
        return owns(caster) && com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline.cancel(caster, sessionId);
    }

    private boolean owns(LivingEntity caster) {
        return succeeded() && sessionId != null && caster.getUUID().equals(casterId);
    }
}
