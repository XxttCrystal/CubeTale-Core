package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Internal access to vanilla's pre-mitigation damage threshold. */
@Mixin(LivingEntity.class)
public interface LivingDamageFramesAccess {
    @Accessor("lastHurt")
    float cubeMagic$getLastHurt();

    @Accessor("lastHurt")
    void cubeMagic$setLastHurt(float amount);
}
