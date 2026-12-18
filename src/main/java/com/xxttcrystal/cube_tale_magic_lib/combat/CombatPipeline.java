package com.xxttcrystal.cube_tale_magic_lib.combat;

import com.xxttcrystal.cube_tale_magic_lib.api.attribute.AttributeMath;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.CombatActions;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.OffensiveSnapshot;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageClassification;
import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import com.xxttcrystal.cube_tale_magic_lib.registry.DamageBranches;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.item.ItemStack;
import com.xxttcrystal.cube_tale_magic_lib.effect.BaneCritical;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Per-call damage context: nested hurts never share mutable source state or classification. */
public final class CombatPipeline {
    private static final ThreadLocal<Deque<Frame>> FRAMES = ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<Deque<DirectAttack>> DIRECT = ThreadLocal.withInitial(ArrayDeque::new);
    private CombatPipeline() {}

    private record DirectAttack(Entity target, DamageSource source, boolean eligible, ItemStack weapon) {}
    private static final class Frame {
        final LivingEntity target;
        final DamageSource source;
        OffensiveSnapshot attributes;
        boolean eligible;
        boolean critical;
        boolean appliedLifeSteal;
        double healthBefore;
        Frame(LivingEntity target, DamageSource source) { this.target = target; this.source = source; }
    }

    public static final class AttackScope implements AutoCloseable {
        private final DirectAttack attack;
        private boolean closed;
        private AttackScope(DirectAttack attack) { this.attack = attack; }
        @Override public void close() {
            if (!closed) {
                DIRECT.get().removeFirstOccurrence(attack);
                if (DIRECT.get().isEmpty()) DIRECT.remove();
                closed = true;
            }
        }
    }

    public static AttackScope directAttack(Entity target, DamageSource source) {
        return directAttack(target, source, ItemStack.EMPTY);
    }

    public static AttackScope directAttack(Entity target, DamageSource source, ItemStack weapon) {
        DirectAttack attack = new DirectAttack(target, source, true, weapon);
        DIRECT.get().push(attack);
        return new AttackScope(attack);
    }

    /** A reaction component keeps attribution and attributes, but never gains direct-attack bonuses. */
    public static AttackScope reactionDamage(Entity target, DamageSource source) {
        DirectAttack attack = new DirectAttack(target, source, false, ItemStack.EMPTY);
        DIRECT.get().push(attack);
        return new AttackScope(attack);
    }

    public static ItemStack attackWeapon(Entity target, DamageSource source) {
        for (DirectAttack attack : DIRECT.get()) {
            if (attack.target == target && attack.source == source) return attack.weapon;
        }
        return ItemStack.EMPTY;
    }

    public static void begin(LivingEntity entity, DamageSource source) {
        FRAMES.get().push(new Frame(entity, source));
    }

    public static void end(LivingEntity entity, DamageSource source) {
        Frame frame = find(entity, source);
        if (frame != null) FRAMES.get().removeFirstOccurrence(frame);
        if (FRAMES.get().isEmpty()) FRAMES.remove();
    }

    @Nullable private static Frame find(LivingEntity entity, DamageSource source) {
        for (Frame frame : FRAMES.get()) if (frame.target == entity && frame.source == source) return frame;
        return null;
    }

    /** Direct-hit eligibility, also used when the damage entry hook replaces a source identity. */
    public static boolean isDirectAttack(Entity target, DamageSource source) {
        for (DirectAttack attack : DIRECT.get()) {
            if (attack.target == target && attack.source == source) return attack.eligible;
        }
        return isDirectProjectile(source);
    }

    public static void incoming(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide) return;
        LivingEntity entity = event.getEntity();
        DamageSource source = event.getSource();
        Frame frame = find(entity, source);
        OffensiveSnapshot attributes = OffensiveSnapshot.fromSource(source);
        if (frame != null) {
            frame.attributes = attributes;
            frame.healthBefore = Vitality.getLogicalHealth(entity);
            frame.eligible = isDirectAttack(entity, source);
        }
        boolean sourced = source.getEntity() != null || attributes.owner() != null;
        boolean self = source.getEntity() == entity || entity.getUUID().equals(attributes.owner());
        if (sourced && !self
                && !(source instanceof com.xxttcrystal.cube_tale_magic_lib.api.damage.ClassifiedDamageSource classified
                        && classified.bypassesDodge())
                && entity.getRandom().nextDouble() < ModAttributes.value(entity, "dodge_chance")) {
            event.setCanceled(true);
            return;
        }
        float amount = AttributeMath.amount(event.getAmount());
        // Preserve original non-damaging throws: a zero-base snowball never gains attack damage.
        if (amount > 0 && isDirectAttack(entity, source) && source.getDirectEntity() instanceof Projectile)
            amount = AttributeMath.amount((double)amount + attributes.value("projectile_damage_bonus"));
        for (String scope : scopes(source))
            amount = AttributeMath.multiply(amount, attributes.value(scope + "_damage_multiplier"));
        if (frame != null && frame.eligible && amount > 0) {
            var critical = CombatActions.rollCritical(attributes, entity.getRandom(), amount);
            amount = critical.damage();
            frame.critical = critical.critical();
            if (frame.critical && source.getEntity() instanceof LivingEntity attacker)
                BaneCritical.apply(entity, attacker, attackWeapon(entity, source), attributes);
        }
        event.setAmount(amount);
    }

    /** Vanilla armor/magic are already evaluated exactly once; this is before absorption. */
    public static float resist(LivingEntity target, DamageSource source, float amount) {
        if (DamageClassification.usesForcedDamageRules(source) || DamageClassification.usesTrueDamageRules(source)) return amount;
        Frame frame = find(target, source);
        OffensiveSnapshot attributes = frame == null || frame.attributes == null
                ? OffensiveSnapshot.fromSource(source) : frame.attributes;
        double finalPen = attributes.value("final_damage_penetration");
        for (String scope : scopes(source)) {
            double resistance = ModAttributes.value(target, scope + "_damage_resistance");
            double penetration = attributes.value(scope + "_damage_penetration");
            amount = AttributeMath.multiply(amount, Math.max(0, 1 - (resistance - penetration - finalPen)));
        }
        return AttributeMath.multiply(amount,
                Math.max(0, 1 - (ModAttributes.value(target, "final_damage_resistance") - finalPen)));
    }

    public static float finalMultiplier(LivingEntity target, DamageSource source, float amount) {
        Frame frame = find(target, source);
        OffensiveSnapshot attributes = frame == null || frame.attributes == null
                ? OffensiveSnapshot.fromSource(source) : frame.attributes;
        return AttributeMath.multiply(amount, attributes.value("final_damage_multiplier"));
    }

    public static void afterDamage(LivingDamageEvent.Post event) {
        if (event.getEntity().level().isClientSide) return;
        Frame frame = find(event.getEntity(), event.getSource());
        if (frame == null || !frame.eligible || frame.appliedLifeSteal) return;
        boolean lostHealth = event.getNewDamage() > 0
                || frame.healthBefore > Vitality.getLogicalHealth(event.getEntity());
        if (frame.critical && event.getOriginalDamage() > 0
                && event.getEntity().level() instanceof ServerLevel level)
            level.sendParticles(ParticleTypes.CRIT, event.getEntity().getX(), event.getEntity().getY(0.5),
                    event.getEntity().getZ(), 10, 0.25, 0.4, 0.25, 0.1);
        if (lostHealth && event.getSource().getEntity() instanceof LivingEntity attacker) {
            frame.appliedLifeSteal = true;
            CombatActions.tryLifeSteal(attacker, true, frame.attributes.value("life_steal"));
        }
    }

    /** Called by the armor argument mixin; never modifies defender attributes. */
    public static float effectiveArmor(LivingEntity target, DamageSource source, float original, boolean toughness) {
        if (DamageClassification.usesForcedDamageRules(source)) return original;
        Frame frame = find(target, source);
        OffensiveSnapshot attributes = frame == null || frame.attributes == null
                ? OffensiveSnapshot.fromSource(source) : frame.attributes;
        return AttributeMath.effectiveArmor(original, toughness ? 0 : attributes.value("armor_penetration_ratio"), attributes.value(toughness
                ? "armor_toughness_penetration" : "armor_penetration"));
    }

    /** Only the original direct shot, never an explosion, potion, DoT, or thorns callback. */
    public static boolean isDirectProjectile(DamageSource source) {
        if (!(source.getDirectEntity() instanceof Projectile)) return false;
        return source.is(DamageTypes.ARROW) || source.is(DamageTypes.TRIDENT) || source.is(DamageTypes.MOB_PROJECTILE)
                || source.is(DamageTypes.SPIT) || source.is(DamageTypes.WIND_CHARGE) || source.is(DamageTypes.FIREBALL)
                || source.is(DamageTypes.UNATTRIBUTED_FIREBALL) || source.is(DamageTypes.WITHER_SKULL)
                || source.is(DamageTypes.THROWN);
    }

    public static List<String> scopes(DamageSource source) {
        List<String> result = new ArrayList<>();
        var branch = DamageClassification.branch(source);
        var visited = new HashSet<net.minecraft.resources.ResourceKey<com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageBranch>>();
        while (branch != null && visited.add(branch)) {
            if (branch.location().getNamespace().equals("cube_tale_magic_lib")) {
                String path = branch.location().getPath();
                if (!path.equals("final") && ModAttributes.DAMAGE_SCOPES.contains(path)) result.add(path);
            }
            var node = DamageBranches.REGISTRY.get(branch);
            branch = node == null ? null : node.parent();
        }
        return result;
    }
}
