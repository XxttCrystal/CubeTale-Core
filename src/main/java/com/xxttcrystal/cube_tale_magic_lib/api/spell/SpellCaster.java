package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;

/**
 * Server entry points of the spell pipeline. Any {@link LivingEntity} can cast: players, mobs, or commands via
 * {@link CastSource#COMMAND}. Calls on the logical client return {@link CastFailure#INVALID_CASTER}.
 */
public final class SpellCaster {
    private SpellCaster() {}

    /** Starts a single spell. {@code target} overrides acquisition; {@code null} uses the spell's targeting spec. */
    public static CastResult cast(LivingEntity caster, Holder<Spell> spell, CastSource source, @Nullable SpellTarget target) {
        return SpellPipeline.cast(caster, spell, source, target);
    }

    public static CastResult cast(LivingEntity caster, Holder<Spell> spell, CastSource source) {
        return cast(caster, spell, source, null);
    }

    /** Casts a spell at an explicit level (e.g. the level carried by a spell core). */
    public static CastResult cast(LivingEntity caster, Holder<Spell> spell, CastSource source, int level) {
        return SpellPipeline.cast(caster, spell, source, null, level);
    }

    public static CastResult cast(LivingEntity caster, Holder<Spell> spell, CastSource source, @Nullable SpellTarget target, int level) {
        return SpellPipeline.cast(caster, spell, source, target, level);
    }

    /** Starts a cast and returns an ownership token, including for synchronous instant casts. */
    public static CastControl castControlled(LivingEntity caster, Holder<Spell> spell, CastSource source, CastOptions options) {
        return SpellPipeline.castControlled(caster, spell, source, options);
    }

    public static CastControl castChainControlled(LivingEntity caster, Holder<SpellChain> chain, CastSource source, CastOptions options) {
        return SpellPipeline.castChainControlled(caster, chain, source, options);
    }

    /**
     * Generic checks only: no hooks, events, custom selectors, mutations, or attachment allocation.
     * Mana uses the registered cost; dynamic cost overrides and custom targets are checked only at actual start.
     */
    public static CastResult readiness(LivingEntity caster, Holder<Spell> spell, CastSource source, CastOptions options) {
        return SpellPipeline.readiness(caster, spell, source, options, false);
    }

    /** ignoreBusy is intended for evaluating an explicitly permitted replacement before cancelling its owner. */
    public static CastResult readiness(LivingEntity caster, Holder<Spell> spell, CastSource source, CastOptions options, boolean ignoreBusy) {
        return SpellPipeline.readiness(caster, spell, source, options, ignoreBusy);
    }

    public static CastResult chainReadiness(LivingEntity caster, Holder<SpellChain> chain, CastSource source, CastOptions options, boolean ignoreBusy) {
        return SpellPipeline.chainReadiness(caster, chain, source, options, ignoreBusy);
    }

    /**
     * Casts a chain: starts it at the head, or advances a waiting {@link SpellChain.Advance#MANUAL} step.
     * Fails with {@link CastFailure#CHAIN_BUSY} while another chain is pending or a segment is still chanting. A chain waiting
     * for a MANUAL recast lets single spells through unless it was built {@link SpellChain.Builder#exclusive()}.
     */
    public static CastResult castChain(LivingEntity caster, Holder<SpellChain> chain, CastSource source, @Nullable SpellTarget target) {
        return SpellPipeline.castChain(caster, chain, source, target);
    }

    public static CastResult castChain(LivingEntity caster, Holder<SpellChain> chain, CastSource source) {
        return castChain(caster, chain, source, null);
    }

    /**
     * Releases a held {@link CastMode#CHARGE_HOLD} or stops a {@link CastMode#CONTINUOUS} channel.
     * Regular {@link CastMode#CHANT_RELEASE} chants keep running; returns false when release has no effect.
     * Player input calls this on physical release only for charged casts; channels continue after the input is released.
     */
    public static boolean release(LivingEntity caster) { return SpellPipeline.release(caster); }

    public static boolean release(LivingEntity caster, int castId) { return SpellPipeline.release(caster, castId); }

    /** Cancels the active cast (no resolve) and ends any pending chain. */
    public static boolean cancel(LivingEntity caster) { return SpellPipeline.cancel(caster, CastEndReason.CANCELLED); }

    public static boolean cancel(LivingEntity caster, int castId) { return SpellPipeline.cancel(caster, castId); }

    public static Optional<SpellCastContext> activeCast(LivingEntity caster) { return SpellPipeline.active(caster); }

    public static boolean isCasting(LivingEntity caster) { return activeCast(caster).isPresent(); }

    /** Level the caster casts a spell at: a player's stored level, the spell's lowest level for anyone else. */
    public static int level(LivingEntity caster, Spell spell) {
        return caster instanceof net.minecraft.world.entity.player.Player player
                ? com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.level(player, spell)
                : spell.properties().level();
    }

    /** Ticks until usable: forced cooldown, charge cast interval, or recovery when out of layers. */
    public static int cooldown(LivingEntity caster, Holder<Spell> spell) { return SpellPipeline.cooldown(caster, spell); }

    /** Stored layers and recovery/interval timers. Non-charge spells report zero layers. Server query. */
    public static ChargeStatus charges(LivingEntity caster, Holder<Spell> spell) { return SpellPipeline.charges(caster, spell); }

    public static int restoreCharges(LivingEntity caster, Holder<Spell> spell, int count) {
        return SpellPipeline.restoreCharges(caster, spell, count);
    }

    public record ChargeStatus(int current, int max, int rechargeRemaining, int rechargeTotal,
                               int intervalRemaining, int intervalTotal) {}

    public static int chainCooldown(LivingEntity caster, Holder<SpellChain> chain) { return SpellPipeline.chainCooldown(caster, chain); }

    /** Sets this chain and its head spell cooldown together without changing other skills. */
    public static void setChainCooldown(LivingEntity caster, Holder<SpellChain> chain, int ticks) {
        SpellPipeline.setChainCooldown(caster, chain, ticks);
    }

    public static void setCooldown(LivingEntity caster, Holder<Spell> spell, int ticks) { SpellPipeline.setCooldown(caster, spell, ticks); }

    /** Clears cooldowns and intervals and restores all charge pools to full. */
    public static void clearCooldowns(LivingEntity caster) { SpellPipeline.clearCooldowns(caster); }

    /** Refreshes only the selected spells, their charge pools, cast intervals and chains headed by them. */
    public static void refresh(LivingEntity caster, java.util.Collection<Spell> spells) {
        SpellPipeline.recover(caster, spells, 0, true);
    }

    /** Advances existing cooldowns and sequential recharge clocks without ending an active cast or chain. */
    public static void advanceRecovery(LivingEntity caster, java.util.Collection<Spell> spells, int ticks) {
        if (ticks > 0) SpellPipeline.recover(caster, spells, ticks, false);
    }

    /**
     * Extend an open manual step to its full window from now, including a coexisting chain.
     * Keeps the original earliest recast time, segment count, costs and cooldowns.
     * Returns false if the chain is missing, expired, casting or waiting for an automatic step.
     */
    public static boolean refreshManualWindow(LivingEntity caster, Holder<SpellChain> chain) {
        return SpellPipeline.refreshManualWindow(caster, chain);
    }

    /** Pending chain step, if any: chain id, node index, remaining window/delay. */
    public static Optional<ChainStatus> chainStatus(LivingEntity caster) { return SpellPipeline.chainStatus(caster); }

    public record ChainStatus(Holder<SpellChain> chain, int node, int segments, int remainingTicks, boolean casting) {}
}
