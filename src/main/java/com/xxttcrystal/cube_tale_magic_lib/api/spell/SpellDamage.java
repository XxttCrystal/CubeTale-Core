package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import com.xxttcrystal.cube_tale_magic_lib.api.combat.CombatActions;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.ProjectileCombat;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageTransformEvent;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.projectile.SpellProjectile;
import java.util.Objects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Damage dealt by spells. Rule (user, 2026-10-24): spell damage ignores the target's current hurt invulnerability
 * frames, so several projectiles of one cast all land, and still grants the normal frames afterwards. The policy is a
 * parameter and {@link InvulnerabilityEvent} lets other content change it per hit. Damage goes through the regular
 * hurt chain ({@link CombatActions#hurt}, or {@link ProjectileCombat#hurt} when the direct entity is a projectile).
 */
public final class SpellDamage {
    private static final ThreadLocal<CombinedHit> COMBINED_HIT = new ThreadLocal<>();
    private SpellDamage() {}

    /** Installs the server damage-entry listener once during the library's initialization. */
    public static void registerEvents() { NeoForge.EVENT_BUS.addListener(SpellDamage::attachSecondary); }

    private static final class CombinedHit {
        final LivingEntity target;
        final DamageSource primary, secondary;
        final float extra;
        final boolean onHitOnly;
        boolean attached;
        CombinedHit(LivingEntity target, DamageSource primary, DamageSource secondary, float extra, boolean onHitOnly) {
            this.target = target;
            this.primary = primary;
            this.secondary = secondary;
            this.extra = extra;
            this.onHitOnly = onHitOnly;
        }
    }

    private static void attachSecondary(DamageTransformEvent event) {
        CombinedHit hit = COMBINED_HIT.get();
        if (hit != null && !hit.attached && event.getEntity() == hit.target
                && event.getOriginalSource() == hit.primary) {
            hit.attached = true;
            if (hit.extra > 0) {
                if (hit.onHitOnly) event.addOnHitDamage(hit.secondary, hit.extra);
                else event.addSecondaryDamage(hit.secondary, hit.extra);
            }
        }
    }

    /** How a spell hit treats hurt invulnerability frames. */
    public enum Invulnerability {
        /** Default: ignore remaining frames, then grant the normal frames. */
        IGNORE_AND_GRANT,
        /** Ignore remaining frames and keep the target's previous frame count (no new frames). */
        IGNORE,
        /** Vanilla behaviour: remaining frames can block or reduce the hit. */
        RESPECT
    }

    public static boolean hurt(Entity target, DamageSource source, float amount) {
        return hurt(target, source, amount, Invulnerability.IGNORE_AND_GRANT);
    }

    /**
     * One spell attack with an independently settled secondary component. It shares the primary's frame policy,
     * retains standard hurt handling for both types and does not repeat direct-hit bonuses, critical hits or life steal.
     */
    public static boolean hurt(LivingEntity target, DamageSource primary, float amount,
                                DamageSource secondary, float extra) {
        return combined(target, primary, amount, secondary, extra, false);
    }

    public static boolean hurtWithOnHitDamage(LivingEntity target, DamageSource primary, float amount,
                                               DamageSource secondary, float extra) {
        return combined(target, primary, amount, secondary, extra, true);
    }

    private static boolean combined(LivingEntity target, DamageSource primary, float amount,
                                    DamageSource secondary, float extra, boolean onHitOnly) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(primary, "primary");
        Objects.requireNonNull(secondary, "secondary");
        if (!Float.isFinite(extra) || extra < 0) throw new IllegalArgumentException("secondary damage must be finite and nonnegative");
        CombinedHit previous = COMBINED_HIT.get();
        COMBINED_HIT.set(new CombinedHit(target, primary, secondary, extra, onHitOnly));
        try {
            return hurt(target, primary, amount);
        } finally {
            if (previous == null) COMBINED_HIT.remove(); else COMBINED_HIT.set(previous);
        }
    }

    public static boolean hurt(Entity target, DamageSource source, float amount, Invulnerability policy) {
        return hurt(target, source, amount, policy, ItemStack.EMPTY);
    }

    static boolean hurt(Entity target, DamageSource source, float amount, Invulnerability policy, ItemStack weapon) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(source, "source");
        if (!Float.isFinite(amount) || amount < 0) throw new IllegalArgumentException("damage must be finite and nonnegative");
        boolean permitted = source.getDirectEntity() instanceof SpellProjectile projectile
                ? projectile.canDamage(target) : SpellRelations.canDamage(source.getEntity(), target);
        if (!permitted) return false;
        var event = NeoForge.EVENT_BUS.post(new InvulnerabilityEvent(target, source, amount, policy));
        Invulnerability chosen = event.policy();
        LivingEntity living = target instanceof LivingEntity entity ? entity : null;
        int previous = living == null ? 0 : living.invulnerableTime;
        if (living != null && chosen != Invulnerability.RESPECT) living.invulnerableTime = 0;
        boolean hurt = false;
        try {
            hurt = source.getDirectEntity() instanceof Projectile projectile
                    ? ProjectileCombat.hurt(target, projectile, source, amount)
                    : CombatActions.hurt(target, source, amount, weapon);
            return hurt;
        } finally {
            if (living != null && (!hurt || chosen == Invulnerability.IGNORE)) living.invulnerableTime = previous;
        }
    }

    /** Posted before every spell hit on the game bus; set another policy for special targets or effects. */
    public static final class InvulnerabilityEvent extends Event {
        private final Entity target;
        private final DamageSource source;
        private final float amount;
        private Invulnerability policy;

        public InvulnerabilityEvent(Entity target, DamageSource source, float amount, Invulnerability policy) {
            this.target = target;
            this.source = source;
            this.amount = amount;
            this.policy = policy;
        }

        public Entity target() { return target; }
        public DamageSource source() { return source; }
        public float amount() { return amount; }
        public Invulnerability policy() { return policy; }
        public void setPolicy(Invulnerability value) { policy = Objects.requireNonNull(value, "policy"); }
    }
}
