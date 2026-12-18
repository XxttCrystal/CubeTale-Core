package com.xxttcrystal.cube_tale_magic_lib.api.damage;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

/** Last server-side reduction after all attribute layers, before spending absorption or health. */
public final class BeforeAbsorptionEvent extends LivingEvent {
    private final DamageSource source;
    private float amount;

    public BeforeAbsorptionEvent(LivingEntity target, DamageSource source, float amount) {
        super(target);
        this.source = source;
        this.amount = amount;
    }

    public DamageSource source() { return source; }
    public float amount() { return amount; }
    public void reduce(float amount) {
        if (!Float.isFinite(amount) || amount < 0) throw new IllegalArgumentException("Invalid reduction");
        this.amount = Math.max(0, this.amount - amount);
    }
}
