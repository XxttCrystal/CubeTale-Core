package com.xxttcrystal.cube_tale_magic_lib.api.damage;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

/**
 * Server-side damage entry before vanilla immunity and reduction checks. Replacing the source and amount
 * changes this same hurt call; listeners must not replay hurt. Posted once for Player's inherited hurt chain.
 */
public final class DamageTransformEvent extends LivingEvent implements net.neoforged.bus.api.ICancellableEvent {
    private final DamageSource originalSource;
    private final float originalAmount;
    private DamageSource source;
    private float amount;
    private final List<SecondaryDamage> secondaryDamage = new ArrayList<>();
    private final List<Consumer<Boolean>> afterDamage = new ArrayList<>();
    private final java.util.Set<SecondaryDamage> meleeComponents = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    private final java.util.Set<SecondaryDamage> onHitComponents = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    /** An independent reaction component, not another execution of the original attack. */
    public record SecondaryDamage(DamageSource source, float amount) {
        public SecondaryDamage { validate(source, amount); }
    }

    public DamageTransformEvent(LivingEntity entity, DamageSource source, float amount) {
        super(entity);
        this.originalSource = Objects.requireNonNull(source, "source");
        this.originalAmount = amount;
        this.source = source;
        this.amount = amount;
    }

    public DamageSource getOriginalSource() { return originalSource; }
    public float getOriginalAmount() { return originalAmount; }
    public DamageSource getSource() { return source; }
    public float getAmount() { return amount; }

    /** Atomically replaces the effective input for the remainder of this hurt call. */
    public void setDamage(DamageSource source, float amount) {
        validate(source, amount);
        this.source = source;
        this.amount = amount;
    }

    /** Adds a separate standard hurt component without direct-hit bonuses, critical hits or life steal. */
    public void addSecondaryDamage(DamageSource source, float amount) {
        secondaryDamage.add(new SecondaryDamage(source, amount));
    }

    public void addOnHitDamage(DamageSource source, float amount) {
        var component = new SecondaryDamage(source, amount);
        secondaryDamage.add(component);
        onHitComponents.add(component);
    }

    public boolean requiresPrimaryHit(SecondaryDamage component) { return onHitComponents.contains(component); }

    public void addMeleeDamage(DamageSource source, float amount) {
        var component = new SecondaryDamage(source, amount);
        secondaryDamage.add(component);
        meleeComponents.add(component);
    }

    public boolean isMeleeComponent(SecondaryDamage component) { return meleeComponents.contains(component); }

    /** Runs after all components, with true if any component's hurt call returned true. */
    public void afterDamage(Consumer<Boolean> callback) {
        afterDamage.add(Objects.requireNonNull(callback, "callback"));
    }

    /** Immutable snapshot of the components registered by listeners. */
    public List<SecondaryDamage> getSecondaryDamage() { return List.copyOf(secondaryDamage); }

    /** Immutable snapshot of the callbacks registered by listeners. */
    public List<Consumer<Boolean>> getAfterDamageCallbacks() { return List.copyOf(afterDamage); }

    private static void validate(DamageSource source, float amount) {
        Objects.requireNonNull(source, "source");
        if (!Float.isFinite(amount) || amount < 0) {
            throw new IllegalArgumentException("Damage amount must be finite and nonnegative: " + amount);
        }
    }
}
