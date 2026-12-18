package com.xxttcrystal.cube_tale_magic_lib.mixin.effect;

import javax.annotation.Nullable;
import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MobEffectInstance.class)
public interface MobEffectDurationAccess {
    @Accessor("amplifier")
    void cubeMagic$setAmplifier(int amplifier);

    @Accessor("duration")
    void cubeMagic$setDuration(int ticks);

    @Accessor("hiddenEffect")
    @Nullable MobEffectInstance cubeMagic$getHiddenEffect();

    @Accessor("hiddenEffect")
    void cubeMagic$setHiddenEffect(@Nullable MobEffectInstance hidden);

    @Invoker("setDetailsFrom")
    void cubeMagic$copyDetails(MobEffectInstance source);
}
