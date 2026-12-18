package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.Objects;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/**
 * A registered spell. Instances are shared singletons; per-cast state lives in {@link SpellCastContext}.
 *
 * <p>Lifecycle on the logical server:
 * <ol>
 * <li>Target acquisition and validation from {@link #targetRule()}.</li>
 * <li>{@link #checkPreCast} after the generic checks (casting, cooldown, mana, target) and before {@code SpellPreCastEvent}.</li>
 * <li>{@link #onChantStart}, then {@link #canContinue} and {@link #onChantTick} every chant tick.</li>
 * <li>{@link #onResolve} when the effect happens (once, or every interval for a channel). Mana is spent here.</li>
 * <li>{@link #onComplete} exactly once with the end reason, including interruptions, for cleanup.</li>
 * </ol>
 * Clients never run cast lifecycle hooks; the read-only cost and preview queries also support local presentation.
 */
public abstract class Spell {
    private final SpellProperties properties;

    protected Spell(SpellProperties properties) {
        this.properties = Objects.requireNonNull(properties, "properties");
    }

    /** One-based stage for the chain HUD. Looping spells may replay the same stage. */
    public int chainStage(int completedSegments) { return completedSegments + 1; }

    public boolean reacquireOnManualRecast() { return false; }

    public boolean sharesCharacterChainWindow(Spell other) { return false; }

    public boolean allowsManualStop(SpellCastContext context) { return true; }

    /** Keep an already accepted cast through stun. Does not grant control immunity or permit starting while stunned. */
    public boolean continuesThroughStun() { return false; }

    /** Charge in real ticks and release automatically at chantTicks. Normal held spells still hold indefinitely. */
    public boolean timedCharge() { return false; }

    /** Pay the charge's base cost once at acceptance. Releasing the shot costs nothing further. */
    public boolean prepayCharge() { return false; }

    /** Spend the balance after paying the effective resolve cost. See SpellCastContext.extraManaSpent(). */
    public boolean spendRemainingMana() { return false; }

    /** This spell can only be cast with the current character's skill grant. */
    public boolean characterSkill() { return false; }

    /** A character skill may interrupt the active cast after its own pre-cast checks pass. */
    public boolean interruptsCasting() { return false; }

    /**
     * A non-chain character skill may replace this specific standalone cast, even if it cannot be
     * stopped manually. Queried on both sides for input routing and checked again by the server.
     * This does not bypass cooldowns, control restrictions or pre-cast checks.
     */
    public boolean canReplaceCast(Spell active) { return false; }

    /** Whether a waiting chain makes this other cast skip its chant. This check must be read-only. */
    public boolean canInterleave(SpellCastContext other, int segments) { return false; }

    /**
     * Runs after the other cast passes its resolve event and pays its cost, before its effect.
     * Return true to advance the waiting chain by one segment, or false to preserve its current window.
     * The return value only controls chain advancement; it does not cancel either spell effect.
     */
    public boolean onInterleavedResolve(SpellCastContext other, int segments) { return false; }

    public final SpellProperties properties() { return properties; }

    /**
     * Immutable authored forms for this spell. The selected form is captured at cast start;
     * changing it while a cast is running therefore cannot change that cast's logic.
     */
    public List<SpellForm> forms() { return List.of(SpellForm.DEFAULT); }

    public boolean requiresGroundedCaster() { return false; }

    /** Spell-specific rejection, e.g. needs water nearby. Target is already acquired. */
    public CastResult checkPreCast(SpellCastContext context) { return CastResult.success(); }

    /**
     * Target rule: acquisition, lock policy and MOBA-style indicators in one place. Every spell must define it;
     * return {@link TargetRule#NONE} for untargeted spells. Called on both sides; keep it free of per-cast state
     * (return a constant built once).
     */
    public abstract TargetRule targetRule();

    /** Read-only rule for a captured form; existing single-form spells keep their original rule. */
    public TargetRule targetRule(int formIndex) { return targetRule(); }

    public TargetRule targetRule(LivingEntity caster, int formIndex) { return targetRule(formIndex); }

    /**
     * Read-only local indicator target for the next cast. {@code chainSegment} is the number of already completed
     * segments (zero for a single spell or a chain head). Called on the client with the selected spell level;
     * never mutate entities, attachments or world state here. This only changes presentation: the server still
     * acquires and validates the actual cast target from {@link #targetRule()}.
     */
    public SpellTarget previewTarget(LivingEntity caster, int spellLevel, int chainSegment) {
        return TargetSelector.acquire(caster, targetRule().targeting());
    }

    /** Read-only next-cast preview for the server-mirrored form. Preserves existing preview overrides. */
    public SpellTarget previewTarget(LivingEntity caster, int spellLevel, int chainSegment, int formIndex) {
        return previewTarget(caster, spellLevel, chainSegment);
    }

    /**
     * @deprecated Local previews are now controlled by the player's range-display toggle for all spells.
     * Kept for source and binary compatibility; the renderer no longer reads this flag.
     */
    @Deprecated(since = "0.1.0", forRemoval = false)
    public boolean previewIndicators() { return false; }

    /** Ordinary chant-only shortcut, sampled after target/pre-cast validation and before activation.
     * Returning true skips CHANT_RELEASE preparation, while retaining normal resolve, costs and cooldown.
     * Does not bypass charge-hold requirements or continuous channels. Keep this query free of side effects. */
    public boolean skipChant(SpellCastContext context) { return false; }

    public void onChantStart(SpellCastContext context) {}

    /** Continuous cast check run every chant tick; returning false interrupts with {@link CastEndReason#INTERRUPTED_CONDITION}. */
    public boolean canContinue(SpellCastContext context) { return true; }

    public void onChantTick(SpellCastContext context) {}

    /** Opts into an unscaled continuous channel, including channels without a warmup. */
    public boolean fixedChannelTicks() { return false; }

    /** Resolves this continuous cast once and immediately, without starting its channel. */
    public boolean resolveWithoutChannel(SpellCastContext context) { return false; }

    /** Channel length sampled after pre-cast checks, before the cast becomes active. */
    public int channelTicks(SpellCastContext context) { return properties.chantTicks(); }

    /** Resolve on activation before presentation for continuous spells with no warmup. */
    public boolean resolveAtChannelStart() { return false; }

    /** The effect. {@link SpellCastContext#charge()} is the charge ratio; channels see {@link SpellCastContext#resolveCount()}. */
    public abstract void onResolve(SpellCastContext context);

    /** Always called once when the cast ends. */
    public void onComplete(SpellCastContext context, CastEndReason reason) {}

    /**
     * Read-only registered cost for this level and number of already completed chain segments (zero for a single
     * spell or chain head). Shared by readiness, previews and the spell bar. Keep this free of side effects;
     * properties retain the displayed whole-spell cost when a spell splits it between segments.
     */
    public double manaCost(int spellLevel, int chainSegment) { return properties.manaCost(spellLevel); }

    /** Shared by readiness, the local HUD and the initial cast check for actor-dependent costs. */
    public double manaCost(LivingEntity caster, int spellLevel, int chainSegment) {
        return manaCost(spellLevel, chainSegment);
    }

    /** Mana for one resolve at the cast's fixed level; override for dynamic costs. Events may still modify it. */
    public double manaCost(SpellCastContext context) {
        return manaCost(context.caster(), context.spellLevel(), context.chain() == null ? 0 : context.chain().segment());
    }

    /** Ordinary cooldown at cast end, or time to recover one stored charge. */
    public int cooldownTicks(SpellCastContext context) { return properties.cooldownTicks(); }

    /**
     * Values filled into the description ({@code <spell key>.desc}) as {@code %s} arguments, in order. The codex shows
     * registered values by default, the viewer's actual values with Shift and the formulas with Ctrl. Compute the
     * effect from the same formulas ({@link SpellFormula#evaluate} with {@link SpellFormula.Env#of(SpellCastContext)}).
     */
    public java.util.List<SpellFormula> descriptionValues() { return java.util.List.of(); }

    @Nullable
    public final ResourceLocation id() { return Spells.REGISTRY.getKey(this); }

    public String translationKey() {
        ResourceLocation id = id();
        return id == null ? "spell.unregistered" : id.toLanguageKey("spell");
    }

    public Component displayName() { return Component.translatable(translationKey()); }

    @Override
    public String toString() { return "Spell[" + id() + "]"; }
}
