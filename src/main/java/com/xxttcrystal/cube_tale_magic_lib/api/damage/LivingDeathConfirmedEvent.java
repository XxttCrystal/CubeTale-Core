package com.xxttcrystal.cube_tale_magic_lib.api.damage;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

/**
 * Server-only notification after the complete cancellable death event permits death, including players.
 * Totem protection and critical survival have already failed. This event cannot cancel death; consumers
 * that need the completed attack (including reaction components) must wait for their hurt call to return.
 */
public final class LivingDeathConfirmedEvent extends LivingEvent {
    private final DamageSource source;

    public LivingDeathConfirmedEvent(LivingEntity entity, DamageSource source) {
        super(entity);
        this.source = java.util.Objects.requireNonNull(source);
    }

    public DamageSource source() { return source; }
}
