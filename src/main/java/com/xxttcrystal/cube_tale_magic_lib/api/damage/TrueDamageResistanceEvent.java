package com.xxttcrystal.cube_tale_magic_lib.api.damage;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

/** @deprecated Retained for compatibility. True damage no longer publishes a resistance event. */
@Deprecated
public final class TrueDamageResistanceEvent extends LivingEvent {
    private final DamageSource source;
    private final float originalDamage;
    private float newDamage;

    public TrueDamageResistanceEvent(LivingEntity entity, DamageSource source, float amount) {
        super(entity);
        if (!Float.isFinite(amount) || amount < 0.0F) {
            throw new IllegalArgumentException("True damage must be finite and non-negative: " + amount);
        }
        this.source = java.util.Objects.requireNonNull(source, "source");
        this.originalDamage = amount;
        this.newDamage = amount;
    }

    public DamageSource getSource() {
        return source;
    }

    public float getOriginalDamage() {
        return originalDamage;
    }

    public float getNewDamage() {
        return newDamage;
    }

    /** Reduce the remaining damage; later listeners cannot undo an earlier resistance. */
    public void setNewDamage(float amount) {
        if (!Float.isFinite(amount) || amount < 0.0F || amount > newDamage) {
            throw new IllegalArgumentException("Special resistance must only reduce remaining damage: " + amount);
        }
        newDamage = amount;
    }
}
