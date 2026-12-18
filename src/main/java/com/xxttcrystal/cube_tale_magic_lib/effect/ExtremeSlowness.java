package com.xxttcrystal.cube_tale_magic_lib.effect;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ExtremeSlowness extends MobEffect {
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, CubeTaleMagicLib.MOD_ID);
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "extreme_slowness");
    public static final DeferredHolder<MobEffect, ExtremeSlowness> EFFECT = EFFECTS.register("extreme_slowness", ExtremeSlowness::new);
    private static final String TOTAL = "cube_tale_magic_lib:extreme_slowness_duration";

    private ExtremeSlowness() {
        super(MobEffectCategory.HARMFUL, MobEffects.MOVEMENT_SLOWDOWN.value().getColor());
        addAttributeModifier(Attributes.MOVEMENT_SPEED, ID, 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    public static void register(IEventBus bus) {
        EFFECTS.register(bus);
        com.xxttcrystal.cube_tale_magic_lib.api.effect.ForcedEffects.registerImmunity((entity, effect) ->
                effect.getEffect().is(EFFECT) && ActionRestrictions.controlImmune(entity));
        NeoForge.EVENT_BUS.addListener((MobEffectEvent.Added event) -> {
            var incoming = event.getEffectInstance();
            var active = event.getOldEffectInstance();
            if (active != null && incoming.getEffect().is(EFFECT))
                ((com.xxttcrystal.cube_tale_magic_lib.mixin.effect.MobEffectDurationAccess)(Object)incoming).cubeMagic$setAmplifier(active.getAmplifier());
        });
        NeoForge.EVENT_BUS.addListener((MobEffectEvent.Applicable event) -> {
            if (event.getEffectInstance().getEffect().is(EFFECT) && ActionRestrictions.controlImmune(event.getEntity()))
                event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        });
    }

    public static double fraction(int remaining, int total) {
        return remaining < 0 ? 1 : Math.clamp((double) remaining / Math.max(1, total), 0, 1);
    }

    @Override public void onEffectStarted(LivingEntity entity, int amplifier) {
        var effect = entity.getEffect(EFFECT);
        if (entity.level().isClientSide || effect == null) return;
        entity.getPersistentData().putInt(TOTAL, effect.getDuration());
        setSlow(entity, 1);
    }

    @Override public boolean shouldApplyEffectTickThisTick(int remaining, int amplifier) { return true; }

    @Override public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        if (!(entity.level() instanceof ServerLevel level)) return true;
        var effect = entity.getEffect(EFFECT);
        if (effect == null || ActionRestrictions.controlImmune(entity)) return false;
        int total = entity.getPersistentData().getInt(TOTAL);
        if (total == 0 || effect.getDuration() > total) {
            total = effect.getDuration(); entity.getPersistentData().putInt(TOTAL, total);
        }
        double strength = fraction(effect.isInfiniteDuration() ? -1 : effect.getDuration() - 1, total);
        setSlow(entity, strength);
        if (effect.isVisible() && !entity.isInvisible() && entity.tickCount % 3 == 0 && strength > 0) {
            level.sendParticles(createParticleOptions(effect), entity.getX(), entity.getY() + entity.getBbHeight() * 0.20, entity.getZ(),
                    1 + (int)Math.floor(4 * strength), entity.getBbWidth() * 0.32, entity.getBbHeight() * 0.09, entity.getBbWidth() * 0.32, 0.015);
        }
        return true;
    }

    private static void setSlow(LivingEntity entity, double strength) {
        var attribute = entity.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attribute == null) return;
        double amount = -0.9 * strength;
        var old = attribute.getModifier(ID);
        if (old != null && old.amount() == amount) return;
        attribute.removeModifier(ID);
        attribute.addPermanentModifier(new AttributeModifier(ID, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    public static double visualSpeed(LivingEntity entity, double actual) {
        var attribute = entity.getAttribute(Attributes.MOVEMENT_SPEED);
        var modifier = attribute == null ? null : attribute.getModifier(ID);
        return modifier == null ? actual : actual / (1 + modifier.amount());
    }
}
