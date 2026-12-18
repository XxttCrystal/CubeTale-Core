package com.xxttcrystal.cube_tale_magic_lib.mixin.effect;

import javax.annotation.Nullable;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntity.class)
public interface LivingEffectUpdateAccess {
    @Invoker("onEffectUpdated")
    void cubeMagic$effectUpdated(MobEffectInstance effect, boolean updateAttributes, @Nullable Entity source);
}
