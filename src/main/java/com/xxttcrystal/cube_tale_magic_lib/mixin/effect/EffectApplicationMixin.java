package com.xxttcrystal.cube_tale_magic_lib.mixin.effect;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ForcedEffects;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.TimedDebuff;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
abstract class EffectApplicationMixin {
    // Only the two-argument application path. Immunity probes, saves, network updates and ticks never rescale.
    @WrapMethod(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z")
    private boolean cubeMagic$duration(MobEffectInstance incoming, Entity source, Operation<Boolean> original) {
        LivingEntity self = (LivingEntity)(Object)this;
        var type = incoming.getEffect().value();
        if (self.level().isClientSide || type.getCategory() != MobEffectCategory.HARMFUL || type.isInstantenous())
            return original.call(incoming, source);
        int duration = incoming.getDuration();
        boolean forced = ForcedEffects.isForced(self, incoming);
        if (!forced && duration > 0) {
            double resistance = ModAttributes.value(self, "effect_resistance");
            if (resistance >= 1) return false;
            duration = (int)Math.min(Integer.MAX_VALUE, Math.round(duration - duration * resistance));
            if (duration == 0) return false;
        }
        if (type instanceof TimedDebuff timed) {
            var active = self.getEffect(incoming.getEffect());
            duration = timed.duration(active == null ? 0 : active.getDuration(), duration);
        }
        if (duration == incoming.getDuration()) return original.call(incoming, source);
        // Never alter a potion template reused for another target.
        var copy = new MobEffectInstance(incoming);
        var access = (MobEffectDurationAccess)(Object)copy;
        access.cubeMagic$setDuration(duration);
        access.cubeMagic$setHiddenEffect(((MobEffectDurationAccess)(Object)incoming).cubeMagic$getHiddenEffect());
        return forced ? ForcedEffects.withDurationCopy(self, copy, () -> original.call(copy, source)) : original.call(copy, source);
    }

    @WrapOperation(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/effect/MobEffectInstance;update(Lnet/minecraft/world/effect/MobEffectInstance;)Z"))
    private boolean cubeMagic$replaceTimer(MobEffectInstance active, MobEffectInstance incoming, Operation<Boolean> original) {
        if (!(incoming.getEffect().value() instanceof TimedDebuff)) return original.call(active, incoming);
        var access = (MobEffectDurationAccess)(Object)active;
        access.cubeMagic$copyDetails(incoming);
        access.cubeMagic$setHiddenEffect(null);
        return true;
    }
}
