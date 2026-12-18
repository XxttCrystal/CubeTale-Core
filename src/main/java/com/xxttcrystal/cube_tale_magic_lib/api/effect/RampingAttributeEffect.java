package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * An ordinary, curable status effect whose independent attribute multiplier ramps up each active tick.
 * Progress is stored with the entity, so loading an active effect resumes its ramp. Removal uses the
 * vanilla attribute template, including milk, expiry and commands. No base attribute values are changed.
 */
public class RampingAttributeEffect extends MobEffect {
    private final Holder<Attribute> attribute;
    private final ResourceLocation modifierId;
    private final String progressKey;
    private final int rampTicks;
    private final double maximumMultiplier;

    public RampingAttributeEffect(MobEffectCategory category, int color, Holder<Attribute> attribute,
                                  ResourceLocation modifierId, int rampTicks, double maximumMultiplier) {
        super(category, color);
        if (rampTicks < 1 || !Double.isFinite(maximumMultiplier) || maximumMultiplier < 0)
            throw new IllegalArgumentException("Invalid attribute ramp");
        this.attribute = attribute;
        this.modifierId = modifierId;
        this.progressKey = modifierId + ":ramp_ticks";
        this.rampTicks = rampTicks;
        this.maximumMultiplier = maximumMultiplier;
        addAttributeModifier(attribute, modifierId, 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    public int rampTicks() { return rampTicks; }
    public double maximumMultiplier() { return maximumMultiplier; }

    public double multiplierAt(int elapsedTicks) {
        double progress = Math.clamp((double) elapsedTicks / rampTicks, 0, 1);
        return 1 + (maximumMultiplier - 1) * progress;
    }

    @Override
    public void onEffectStarted(LivingEntity entity, int amplifier) {
        super.onEffectStarted(entity, amplifier);
        if (!entity.level().isClientSide) entity.getPersistentData().putInt(progressKey, 0);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int remainingTicks, int amplifier) { return true; }

    @Override
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        if (entity.level().isClientSide) return true;
        int elapsed = Math.clamp(entity.getPersistentData().getInt(progressKey), 0, rampTicks);
        elapsed = Math.min(rampTicks, elapsed + 1);
        entity.getPersistentData().putInt(progressKey, elapsed);
        var instance = entity.getAttribute(attribute);
        if (instance != null) {
            double amount = multiplierAt(elapsed) - 1;
            var previous = instance.getModifier(modifierId);
            if (previous == null || Double.compare(previous.amount(), amount) != 0) {
                instance.removeModifier(modifierId);
                instance.addTransientModifier(new AttributeModifier(modifierId, amount,
                        AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
        return true;
    }
}
