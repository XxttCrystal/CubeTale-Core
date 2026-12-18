package com.xxttcrystal.cube_tale_magic_lib.effect;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Paralysis extends MobEffect {
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, CubeTaleMagicLib.MOD_ID);
    public static final DeferredHolder<MobEffect, Paralysis> EFFECT = EFFECTS.register("paralysis", Paralysis::new);

    private Paralysis() { super(MobEffectCategory.HARMFUL, 0x87CFFD); }

    public static void register(IEventBus bus) {
        EFFECTS.register(bus);
        com.xxttcrystal.cube_tale_magic_lib.api.effect.ForcedEffects.registerImmunity((entity, effect) ->
                effect.getEffect().is(EFFECT) && ActionRestrictions.controlImmune(entity));
        ActionRestrictions.register(entity -> entity.hasEffect(EFFECT), entity -> 1);
        NeoForge.EVENT_BUS.addListener((MobEffectEvent.Applicable event) -> {
            if (event.getEffectInstance().getEffect().is(EFFECT) && ActionRestrictions.controlImmune(event.getEntity()))
                event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        });
    }

    @Override public void onEffectStarted(LivingEntity entity, int amplifier) { ActionRestrictions.interrupt(entity); }
    @Override public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) { return duration % 3 == 0; }
    @Override public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        if (entity.level() instanceof ServerLevel level && !entity.isInvisible() && !ActionRestrictions.controlImmune(entity)) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, entity.getX(), entity.getY(.5), entity.getZ(), 5,
                    entity.getBbWidth()*.5, entity.getBbHeight()*.35, entity.getBbWidth()*.5, .055);
        }
        return true;
    }
}
