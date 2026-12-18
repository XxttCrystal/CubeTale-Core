package com.xxttcrystal.cube_tale_magic_lib.spell;

import com.xxttcrystal.cube_tale_magic_lib.api.form.PlayerForms;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastEndReason;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastFailure;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastResult;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastOptions;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastControl;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCastContext;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellChain;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellForms;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellResourceIds;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetRule;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetSelector;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetingSpec;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.event.SpellChainEndEvent;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.event.SpellEvent;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/** Server-authoritative spell lifecycle. All state transitions go through this class. */
public final class SpellPipeline {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final ResourceLocation CHANT_SLOW_ID =
            ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "spell_chant_slow");
    /** Upper bound of resolves a fast channel may perform in one game tick. */
    static final int MAX_RESOLVES_PER_TICK = 8;

    private SpellPipeline() {}

    // ---------------------------------------------------------------- entry points

    public static CastResult cast(LivingEntity caster, Holder<Spell> spell, CastSource source, @Nullable SpellTarget target) {
        return cast(caster, spell, source, target, SpellCaster.level(caster, spell.value()));
    }

    public static CastResult cast(LivingEntity caster, Holder<Spell> spell, CastSource source, @Nullable SpellTarget target, int level) {
        return castControlled(caster, spell, source, CastOptions.DEFAULT.withTarget(target).withLevel(level)).result();
    }

    public static CastControl castControlled(LivingEntity caster, Holder<Spell> spell, CastSource source, CastOptions options) {
        CastResult ready = readiness(caster, spell, source, options, false, false);
        if (!ready.succeeded()) return new CastControl(ready, null, null);
        SpellCasterData data = SpellAttachments.data(caster);
        UUID session = UUID.randomUUID();
        if (source == CastSource.FORM && caster instanceof Player player)
            options = options.withLevel(formSkillLevel(player, key(spell)));
        SpellCastContext previous = data.active;
        CastResult result = start(caster, data, spell, source, options, null, null,
                boundedLevel(caster, spell.value(), source, options.level()), session, shouldSpendMana(caster, source),
                previous == null ? null : () -> end(previous, CastEndReason.REPLACED));
        return new CastControl(result, caster.getUUID(), result.succeeded() ? session : null);
    }

    /** Pure generic readiness. Custom selectors, dynamic cost hooks, and spell checks run only on actual start. */
    public static CastResult readiness(LivingEntity caster, Holder<Spell> spell, CastSource source, CastOptions options, boolean ignoreBusy) {
        return readiness(caster, spell, source, options, ignoreBusy, true);
    }

    private static CastResult readiness(LivingEntity caster, Holder<Spell> spell, CastSource source, CastOptions options,
                                        boolean ignoreBusy, boolean estimateMana) {
        if (!validCaster(caster)) return CastResult.fail(CastFailure.INVALID_CASTER);
        if (spell.value().characterSkill() && Spells.CHAIN_REGISTRY.containsKey(key(spell)))
            return CastResult.fail(CastFailure.SPELL_REJECTED);
        if (com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions.stunned(caster))
            return CastResult.fail(CastFailure.SPELL_REJECTED);
        SpellCasterData data = SpellAttachments.existing(caster);
        if (!ignoreBusy && data != null && data.active != null
                && (data.active.chain() != null || !spell.value().characterSkill()
                    || !spell.value().canReplaceCast(data.active.spell())))
            return CastResult.fail(CastFailure.ALREADY_CASTING);
        if (!ignoreBusy && data != null && data.chain != null && !allowsOtherSpells(data.chain))
            return CastResult.fail(CastFailure.CHAIN_BUSY);
        if (spell.value().characterSkill() && (source != CastSource.PLAYER || !(caster instanceof Player player)
                || !com.xxttcrystal.cube_tale_magic_lib.api.spell.CharacterSkills.canUse(player, spell.value())))
            return CastResult.fail(CastFailure.NOT_LEARNED);
        // Players must have learned the spell for their own casts; cores, commands and the API skip this.
        if (source == CastSource.FORM) {
            if (!(caster instanceof Player player) || formSkillLevel(player, key(spell)) == 0)
                return CastResult.fail(CastFailure.NOT_LEARNED);
            options = options.withLevel(formSkillLevel(player, key(spell)));
        }
        if (source == CastSource.PLAYER && caster instanceof Player player
                && !spell.value().characterSkill() && !knowsWithoutAllocation(player, spell.value()))
            return CastResult.fail(CastFailure.NOT_LEARNED);
        if (source.respectsCooldown() && cooldown(caster, spell) > 0)
            return CastResult.fail(CastFailure.ON_COOLDOWN);
        return genericInputs(caster, spell, source, options, estimateMana && shouldSpendMana(caster, source), 0);
    }

    /**
     * A waiting chain lets other single spells through only while it waits for a MANUAL recast and its chain allows
     * it; a chanting segment or a pending AUTO step still blocks. Another chain is never started over a waiting one.
     */
    private static boolean allowsOtherSpells(SpellCasterData.ChainState state) {
        if (state.casting) return false;
        var holder = Spells.CHAIN_REGISTRY.getHolder(state.chainId);
        if (holder.isEmpty() || !holder.get().value().allowOtherSpells()) return false;
        var nodes = holder.get().value().nodes();
        return state.node >= 0 && state.node < nodes.size() && nodes.get(state.node).advance() == SpellChain.Advance.MANUAL;
    }

    private static boolean sharesWindow(SpellCasterData.ChainState state, Spell head) {
        var chain = Spells.CHAIN_REGISTRY.get(state.chainId);
        if (state.casting || chain == null || chain.node(state.node).advance() != SpellChain.Advance.MANUAL) return false;
        Spell other = chain.head().spell().value();
        return head.characterSkill() && other.characterSkill()
                && (head.sharesCharacterChainWindow(other) || other.sharesCharacterChainWindow(head));
    }

    private static SpellCasterData.ChainState findChain(SpellCasterData data, ResourceLocation id) {
        if (data.chain != null && data.chain.chainId.equals(id)) return data.chain;
        return data.companion != null && data.companion.chainId.equals(id) ? data.companion : null;
    }

    private static int formSkillLevel(Player player, ResourceLocation spell) {
        return PlayerForms.skill(player, spell).map(skill -> skill.level()).orElse(0);
    }

    private static int boundedLevel(LivingEntity caster, Spell spell, CastSource source, int requested) {
        int normal = spell.properties().level();
        int max = spell.properties().maxLevel();
        if (source == CastSource.FORM) return Math.clamp(requested, normal, max);
        if (caster instanceof Player player && spell.id() != null) {
            SpellKnowledge knowledge = knowledgeWithoutAllocation(player);
            int usable = player.getAbilities().instabuild ? max : Math.max(normal,
                    Math.min(max, knowledge.maxLevels().getOrDefault(spell.id(), normal)));
            Integer selected = knowledge.levels().get(spell.id());
            if (selected != null) normal = Math.max(normal, Math.min(usable, selected));
            if (source == CastSource.PLAYER) max = usable;
        }
        int level = requested > 0 ? requested : normal;
        return Math.max(spell.properties().level(), Math.min(max, level));
    }

    private static SpellKnowledge knowledgeWithoutAllocation(Player player) {
        SpellKnowledge value = player.getExistingDataOrNull(SpellKnowledge.ATTACHMENT);
        return value != null ? value : SpellKnowledge.EMPTY;
    }

    private static boolean knowsWithoutAllocation(Player player, Spell spell) {
        return spell.id() != null && (player.getAbilities().instabuild || knowledgeWithoutAllocation(player).learned().contains(spell.id()));
    }

    private static CastResult genericInputs(LivingEntity caster, Holder<Spell> spell, CastSource source, CastOptions options,
                                            boolean consumesMana, int chainSegment) {
        SpellCasterData existing = SpellAttachments.existing(caster);
        int form = SpellForms.clamp(spell.value(), existing == null ? 0 : existing.formIndex(key(spell)));
        if (spell.value().requiresGroundedCaster() && !com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.GroundFracture.grounded(caster)) return CastResult.fail(CastFailure.NO_GROUND);
        var rule = spell.value().targetRule(form);
        // Custom selectors are arbitrary extension code; readiness must never invoke them.
        if (options.target() != null || rule.selector() == null) {
            SpellTarget target = rule.targeting().kind() == SpellTarget.Kind.SELF ? SpellTarget.SELF
                    : options.target() != null ? options.target() : TargetSelector.acquire(caster, rule.targeting());
            var failure = requestTargetFailure(caster, rule.targeting(), target, options.fixedAim());
            if (failure.isPresent()) return CastResult.fail(failure.get());
        }
        double cost = spell.value().manaCost(caster, boundedLevel(caster, spell.value(), source, options.level()), chainSegment)
                * multiplier(caster, "mana_cost_multiplier");
        if (consumesMana && Mana.get(caster) + 1e-9 < cost) return CastResult.fail(CastFailure.NOT_ENOUGH_MANA);
        return CastResult.success();
    }

    private static Optional<CastFailure> requestTargetFailure(LivingEntity caster,
            com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetingSpec spec, SpellTarget target, boolean fixedAim) {
        // A direction-only spell (e.g. a frontal punch) has no acquisition range. An AI entity hint
        // supplies the direction and per-segment resampling, while its profile controls engagement range.
        if (fixedAim && spec.kind() == SpellTarget.Kind.NONE) {
            if (target instanceof SpellTarget.EntityTarget entity) {
                var resolved = entity.resolve(caster.level());
                if (resolved == null || !resolved.isAlive() || !TargetSelector.canLock(caster, resolved))
                    return Optional.of(CastFailure.NO_TARGET);
            }
            return Optional.empty();
        }
        return TargetSelector.validate(caster, spec, target, false);
    }

    public static CastResult castChain(LivingEntity caster, Holder<SpellChain> chainHolder, CastSource source,
                                       @Nullable SpellTarget target) {
        return castChainControlled(caster, chainHolder, source, CastOptions.DEFAULT.withTarget(target)).result();
    }

    public static CastResult chainReadiness(LivingEntity caster, Holder<SpellChain> holder, CastSource source,
                                           CastOptions options, boolean ignoreBusy) {
        return chainReadiness(caster, holder, source, options, ignoreBusy, true);
    }

    private static CastResult chainReadiness(LivingEntity caster, Holder<SpellChain> holder, CastSource source,
                                            CastOptions options, boolean ignoreBusy, boolean estimateMana) {
        if (!validCaster(caster)) return CastResult.fail(CastFailure.INVALID_CASTER);
        SpellChain chain = holder.value();
        Spell head = chain.head().spell().value();
        boolean character = head.characterSkill();
        if (chain.nodes().stream().anyMatch(node -> node.spell().value().characterSkill())
                && (!character || source != CastSource.PLAYER || !(caster instanceof Player player)
                    || !com.xxttcrystal.cube_tale_magic_lib.api.spell.CharacterSkills.canUse(player, head)
                    || chain.nodes().stream().anyMatch(node -> node.spell().value().characterSkill() && node.spell().value() != head)))
            return CastResult.fail(CastFailure.NOT_LEARNED);
        boolean emergency = character && head.interruptsCasting();
        if (!emergency && com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions.stunned(caster))
            return CastResult.fail(CastFailure.SPELL_REJECTED);
        SpellCasterData data = SpellAttachments.existing(caster);
        if (emergency && !ignoreBusy && data != null && data.active != null && !data.active.spell().allowsManualStop(data.active)) return CastResult.fail(CastFailure.ALREADY_CASTING);
        if (!emergency && !ignoreBusy && data != null && data.active != null) return CastResult.fail(CastFailure.ALREADY_CASTING);
        ResourceLocation chainId = chainKey(holder);
        SpellCasterData.ChainState state = data == null || ignoreBusy ? null : data.chain;
        if (state != null && !state.chainId.equals(chainId)) {
            var own = findChain(data, chainId);
            if (own != null || emergency || (data.companion == null && sharesWindow(state, head))) state = own;
        }
        if (state != null) {
            if (!state.chainId.equals(chainId) || state.casting || (state.source != source
                    && (state.source == CastSource.FORM || source == CastSource.FORM))) return CastResult.fail(CastFailure.CHAIN_BUSY);
            if (state.node < 0 || state.node >= chain.nodes().size()) return CastResult.fail(CastFailure.CHAIN_BUSY);
            SpellChain.Node node = chain.node(state.node);
            if (node.advance() != SpellChain.Advance.MANUAL) return CastResult.fail(CastFailure.CHAIN_BUSY);
            if (now(caster) < state.earliest) return CastResult.fail(CastFailure.CHAIN_TOO_EARLY);
            if (now(caster) > state.deadline) return CastResult.fail(CastFailure.CHAIN_BUSY);
            CastOptions next = state.options.nextSegment();
            if (options.target() != null || head.reacquireOnManualRecast()) next = next.withTarget(options.target());
            boolean paidUpfront = state.segments > 0 && chain.upfrontMana();
            return genericInputs(caster, node.spell(), state.source, next, estimateMana && state.consumesMana && !paidUpfront,
                    state.segments);
        }
        if (source == CastSource.FORM) {
            if (!(caster instanceof Player player) || formSkillLevel(player, chainId) == 0)
                return CastResult.fail(CastFailure.NOT_LEARNED);
            options = options.withLevel(formSkillLevel(player, chainId));
        }
        if (source == CastSource.PLAYER && caster instanceof Player player
                && !character && !knowsWithoutAllocation(player, head))
            return CastResult.fail(CastFailure.NOT_LEARNED);
        if (source.respectsCooldown() && ((data != null && remaining(caster, data.chainCooldowns, chainId) > 0)
                || cooldown(caster, chain.head().spell()) > 0))
            return CastResult.fail(CastFailure.ON_COOLDOWN);
        return genericInputs(caster, chain.head().spell(), source, options, estimateMana && shouldSpendMana(caster, source), 0);
    }

    public static CastControl castChainControlled(LivingEntity caster, Holder<SpellChain> chainHolder, CastSource source,
                                                  CastOptions options) {
        CastResult ready = chainReadiness(caster, chainHolder, source, options, false, false);
        if (!ready.succeeded()) return new CastControl(ready, null, null);
        SpellCasterData data = SpellAttachments.data(caster);
        SpellCasterData.ChainState state = findChain(data, chainKey(chainHolder));
        if (state != null) {
            CastOptions next = state.options.nextSegment();
            if (options.target() != null || chainHolder.value().head().spell().value().reacquireOnManualRecast()) next = next.withTarget(options.target());
            CastResult result = castNode(caster, data, chainHolder, state, next);
            return new CastControl(result, caster.getUUID(), result.succeeded() ? state.sessionId : null);
        }
        if (source == CastSource.FORM && caster instanceof Player player)
            options = options.withLevel(formSkillLevel(player, chainKey(chainHolder)));
        state = new SpellCasterData.ChainState(chainKey(chainHolder), source, new net.minecraft.nbt.CompoundTag());
        state.options = options;
        state.consumesMana = shouldSpendMana(caster, source);
        CastResult result = castNode(caster, data, chainHolder, state, options);
        sync(caster);
        return new CastControl(result, caster.getUUID(), result.succeeded() ? state.sessionId : null);
    }

    public static boolean sessionActive(LivingEntity caster, UUID session) {
        if (caster.level().isClientSide) return false;
        SpellCasterData data = SpellAttachments.existing(caster);
        return data != null && ((data.active != null && data.active.sessionId().equals(session))
                || (data.chain != null && data.chain.sessionId.equals(session))
                || (data.companion != null && data.companion.sessionId.equals(session)));
    }

    public static boolean release(LivingEntity caster, UUID session) {
        return active(caster).filter(c -> c.sessionId().equals(session)).isPresent() && release(caster);
    }

    public static boolean release(LivingEntity caster, int castId) {
        return active(caster).filter(c -> c.castId() == castId).isPresent() && release(caster);
    }

    public static boolean cancel(LivingEntity caster, UUID session) {
        if (!sessionActive(caster, session)) return false;
        SpellCasterData data = SpellAttachments.existing(caster);
        if (data.active != null && data.active.sessionId().equals(session)) {
            if (!data.active.spell().allowsManualStop(data.active)) return false;
            end(data.active, CastEndReason.CANCELLED);
        }
        if (data.chain != null && data.chain.sessionId.equals(session))
            finishChain(caster, data, SpellChainEndEvent.Reason.CANCELLED);
        if (data.companion != null && data.companion.sessionId.equals(session))
            finishChain(caster, data, data.companion, SpellChainEndEvent.Reason.CANCELLED);
        return true;
    }

    public static boolean cancel(LivingEntity caster, int castId) {
        SpellCastContext context = active(caster).filter(c -> c.castId() == castId).orElse(null);
        return context != null && cancel(caster, context.sessionId());
    }

    public static boolean release(LivingEntity caster) {
        SpellCastContext context = active(caster).orElse(null);
        if (context == null) return false;
        // Releasing a timed charge completes the cast. It need not permit cancelling or replacing it.
        if (!context.spell().allowsManualStop(context)
                && !(context.properties().mode() == CastMode.CHARGE_HOLD && context.spell().timedCharge())) return false;
        switch (context.properties().mode()) {
            case CHARGE_HOLD -> {
                if (context.charge() + 1e-9 >= context.properties().minCharge()) {
                    if (resolve(context)) end(context, CastEndReason.COMPLETED);
                } else {
                    end(context, CastEndReason.RELEASED_EARLY);
                }
            }
            case CONTINUOUS -> end(context, context.resolveCount() > 0 ? CastEndReason.COMPLETED : CastEndReason.RELEASED_EARLY);
            // Explicit API channel stops remain available; player input releases only CHARGE_HOLD.
            case CHANT_RELEASE, INSTANT -> { return false; }
        }
        return true;
    }

    public static void cancelForm(LivingEntity caster, CastEndReason reason) {
        SpellCasterData data = SpellAttachments.existing(caster);
        if (data == null) return;
        if (data.active != null && data.active.source() == CastSource.FORM) end(data.active, reason);
        if (data.chain != null && data.chain.source == CastSource.FORM && !data.chain.casting)
            finishChain(caster, data, chainEndFor(reason));
    }

    public static void cancelCharacterChain(LivingEntity caster, CastEndReason reason) {
        var data = SpellAttachments.existing(caster);
        if (data == null || data.chain == null) return;
        if (data.companion != null) finishChain(caster, data, data.companion, chainEndFor(reason));
        var chain = Spells.CHAIN_REGISTRY.get(data.chain.chainId);
        if (chain == null || !chain.head().spell().value().characterSkill()) return;
        if (data.chain.casting && data.active != null) end(data.active, reason);
        if (data.chain != null && data.chain.chainId.equals(chain.id())) finishChain(caster, data, chainEndFor(reason));
    }

    public static void cancelCharacterChain(LivingEntity caster, Holder<SpellChain> holder, CastEndReason reason) {
        var data = SpellAttachments.existing(caster);
        if (data == null || !holder.value().head().spell().value().characterSkill()) return;
        var state = findChain(data, chainKey(holder));
        if (state == null) return;
        if (state.casting && data.active != null) end(data.active, reason);
        if (findChain(data, chainKey(holder)) == state) finishChain(caster, data, state, chainEndFor(reason));
    }

    public static void interruptForStun(LivingEntity caster) {
        var data = SpellAttachments.existing(caster);
        if (data != null && data.active != null && data.active.spell().continuesThroughStun()) return;
        if (data != null && waitingEmergencyChain(data.companion)) {
            if (data.active != null) end(data.active, CastEndReason.INTERRUPTED_CONDITION);
            if (!waitingEmergencyChain(data.chain)) finishChain(caster, data, SpellChainEndEvent.Reason.INTERRUPTED);
        } else if (data != null && waitingEmergencyChain(data.chain)) {
            if (data.companion != null) finishChain(caster, data, data.companion, SpellChainEndEvent.Reason.INTERRUPTED);
            if (data.active != null) end(data.active, CastEndReason.INTERRUPTED_CONDITION);
        } else {
            cancel(caster, CastEndReason.INTERRUPTED_CONDITION);
        }
    }

    private static boolean waitingEmergencyChain(@Nullable SpellCasterData.ChainState state) {
        if (state == null || state.casting) return false;
        var chain = Spells.CHAIN_REGISTRY.get(state.chainId);
        if (chain == null) return false;
        Spell head = chain.head().spell().value();
        return head.characterSkill() && head.interruptsCasting();
    }

    public static boolean cancel(LivingEntity caster, CastEndReason reason) {
        if (caster.level().isClientSide) return false;
        SpellCasterData data = SpellAttachments.existing(caster);
        if (data == null) return false;
        if (reason == CastEndReason.CANCELLED && data.active != null && !data.active.spell().allowsManualStop(data.active)) return false;
        boolean changed = false;
        if (data.active != null) {
            end(data.active, reason);
            changed = true;
        }
        // end() may already have closed the chain; a waiting chain is closed here.
        while (data.chain != null && !data.chain.casting) {
            finishChain(caster, data, chainEndFor(reason));
            changed = true;
        }
        return changed;
    }

    public static Optional<SpellCastContext> active(LivingEntity caster) {
        if (caster.level().isClientSide) return Optional.empty();
        SpellCasterData data = SpellAttachments.existing(caster);
        return data == null ? Optional.empty() : Optional.ofNullable(data.active);
    }

    public static int cooldown(LivingEntity caster, Holder<Spell> spell) {
        SpellCasterData data = SpellAttachments.existing(caster);
        int forced = data == null ? 0 : remaining(caster, data.spellCooldowns, key(spell));
        if (!spell.value().properties().hasCharges()) return forced;
        var charge = charges(caster, spell);
        return Math.max(forced, Math.max(charge.intervalRemaining(), charge.current() == 0 ? charge.rechargeRemaining() : 0));
    }

    public static SpellCaster.ChargeStatus charges(LivingEntity caster, Holder<Spell> spell) {
        int max = spell.value().properties().maxCharges();
        SpellCasterData data = SpellAttachments.existing(caster);
        ChargeStateView view = chargeView(caster, data, key(spell), max);
        return new SpellCaster.ChargeStatus(view.current, max, view.remaining, view.total, view.interval, view.intervalTotal);
    }

    private record ChargeStateView(int current, int remaining, int total, int interval, int intervalTotal) {}

    public static int restoreCharges(LivingEntity caster, Holder<Spell> spell, int count) {
        if (caster.level().isClientSide || count <= 0 || !spell.value().properties().hasCharges()) return 0;
        var data = SpellAttachments.existing(caster);
        var state = data == null ? null : data.charges.get(key(spell));
        if (state == null) return 0;
        int max = spell.value().properties().maxCharges();
        updateCharge(state, max, now(caster));
        int restored = Math.min(count, max - state.current);
        if (restored > 0) {
            state.current += restored;
            sync(caster);
        }
        return restored;
    }

    private static ChargeStateView chargeView(LivingEntity caster, @Nullable SpellCasterData data, ResourceLocation id, int max) {
        if (max <= 0 || data == null) return new ChargeStateView(max, 0, 0, 0, 0);
        var state = data.charges.get(id);
        if (state == null) return new ChargeStateView(max, 0, 0, 0, 0);
        long now = now(caster);
        int current = recoveredCharges(state, max, now);
        long next = state.nextRecharge + (long) (current - Math.min(max, state.current)) * state.rechargeTicks;
        return new ChargeStateView(current, current < max ? ticksUntil(next, now) : 0,
                state.rechargeTicks, ticksUntil(state.intervalUntil, now), state.intervalTicks);
    }

    public static int chainCooldown(LivingEntity caster, Holder<SpellChain> chain) {
        SpellCasterData data = SpellAttachments.existing(caster);
        int own = data == null ? 0 : remaining(caster, data.chainCooldowns, chainKey(chain));
        return chain.value().head().spell().value().properties().hasCharges()
                ? Math.max(own, cooldown(caster, chain.value().head().spell())) : own;
    }

    public static void setCooldown(LivingEntity caster, Holder<Spell> spell, int ticks) {
        if (caster.level().isClientSide) return;
        SpellCasterData data = SpellAttachments.data(caster);
        applyCooldown(caster, data, data.spellCooldowns, key(spell), ticks);
        sync(caster);
    }

    public static void setChainCooldown(LivingEntity caster, Holder<SpellChain> chain, int ticks) {
        if (caster.level().isClientSide) return;
        SpellCasterData data = SpellAttachments.data(caster);
        applyCooldown(caster, data, data.chainCooldowns, chainKey(chain), ticks);
        applyCooldown(caster, data, data.spellCooldowns, key(chain.value().head().spell()), ticks);
        sync(caster);
    }

    public static void recover(LivingEntity caster, java.util.Collection<Spell> spells, int ticks, boolean full) {
        if (caster.level().isClientSide || spells.isEmpty() || (!full && ticks <= 0)) return;
        var data = SpellAttachments.existing(caster);
        if (data == null) return;
        long now = now(caster);
        var heads = new java.util.HashSet<ResourceLocation>();
        for (Spell spell : spells) {
            ResourceLocation id = spell.id();
            if (id == null || !heads.add(id)) continue;
            data.spellCooldowns.computeIfPresent(id, (key, until) -> full || until - now <= ticks ? null : until - ticks);
            var state = data.charges.get(id);
            if (state == null) continue;
            if (full) {
                data.charges.remove(id);
                continue;
            }
            int max = spell.properties().maxCharges();
            state.nextRecharge -= ticks;
            state.intervalUntil = Math.max(now, state.intervalUntil - ticks);
            updateCharge(state, max, now);
            if (state.current == max && state.intervalUntil <= now) data.charges.remove(id);
        }
        var iterator = data.chainCooldowns.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var chain = Spells.CHAIN_REGISTRY.get(entry.getKey());
            if (chain == null || !heads.contains(key(chain.head().spell()))) continue;
            if (full || entry.getValue() - now <= ticks) iterator.remove();
            else entry.setValue(entry.getValue() - ticks);
        }
        data.cooldownTotals.keySet().removeIf(id -> !data.spellCooldowns.containsKey(id) && !data.chainCooldowns.containsKey(id));
        sync(caster);
    }

    public static void clearCooldowns(LivingEntity caster) {
        if (caster.level().isClientSide) return;
        SpellCasterData data = SpellAttachments.existing(caster);
        if (data == null) return;
        data.spellCooldowns.clear();
        data.chainCooldowns.clear();
        data.cooldownTotals.clear();
        data.charges.clear();
        sync(caster);
    }

    public static boolean refreshManualWindow(LivingEntity caster, Holder<SpellChain> holder) {
        if (caster.level().isClientSide) return false;
        var data = SpellAttachments.existing(caster);
        if (data == null) return false;
        var state = findChain(data, chainKey(holder));
        if (state == null || state.casting || state.segments == 0) return false;
        long now = now(caster);
        var chain = holder.value();
        if (now > state.deadline || state.node < 0 || state.node >= chain.nodes().size()) return false;
        var node = chain.node(state.node);
        if (node.advance() != SpellChain.Advance.MANUAL) return false;
        state.deadline = now + node.ticks();
        sync(caster);
        return true;
    }

    public static Optional<SpellCaster.ChainStatus> chainStatus(LivingEntity caster) {
        SpellCasterData data = SpellAttachments.existing(caster);
        if (data == null || data.chain == null) return Optional.empty();
        var holder = Spells.CHAIN_REGISTRY.getHolder(data.chain.chainId);
        if (holder.isEmpty()) return Optional.empty();
        int remaining = (int) Math.max(0, data.chain.deadline - now(caster));
        return Optional.of(new SpellCaster.ChainStatus(holder.get(), data.chain.node, data.chain.segments, remaining, data.chain.casting));
    }

    // ---------------------------------------------------------------- lifecycle

    private static CastResult castNode(LivingEntity caster, SpellCasterData data, Holder<SpellChain> chainHolder,
                                       SpellCasterData.ChainState state, @Nullable CastOptions options) {
        SpellChain.Node node = chainHolder.value().node(state.node);
        var link = new SpellCastContext.ChainLink(chainHolder, state.node, state.segments);
        CastOptions request = options != null ? options : state.options.nextSegment();
        return start(caster, data, node.spell(), state.source, request, link, state.data,
                boundedLevel(caster, node.spell().value(), state.source, request.level()), state.sessionId, state.consumesMana, () -> {
                    Spell head = chainHolder.value().head().spell().value();
                    if (head.characterSkill() && head.interruptsCasting() && data.active != null)
                        end(data.active, CastEndReason.REPLACED);
                    if (data.chain != state) {
                        if (data.chain != null && sharesWindow(data.chain, head)) data.companion = data.chain;
                        else while (data.chain != null) finishChain(caster, data, SpellChainEndEvent.Reason.INTERRUPTED);
                        data.persistChain = caster instanceof Player && !head.characterSkill();
                        data.chain = state;
                    }
                    state.casting = true;
                });
    }

    private static CastResult start(LivingEntity caster, SpellCasterData data, Holder<Spell> spell, CastSource source,
                                    CastOptions options, @Nullable SpellCastContext.ChainLink chain,
                                    @Nullable net.minecraft.nbt.CompoundTag chainData, int spellLevel,
                                    UUID session, boolean consumesMana, @Nullable Runnable accepted) {
        SpellCastContext context = new SpellCastContext(caster, spell, source, data.nextCastId++, chain, chainData);
        context.pipelineSetSession(session);
        context.pipelineSetConsumesMana(consumesMana);
        Spell value = spell.value();
        var properties = value.properties();
        CastMode mode = properties.mode();
        boolean hasWarmup = mode == CastMode.CONTINUOUS && properties.warmupTicks() > 0;
        if (hasWarmup) {
            // The opening chant follows the caster's normal chant modifiers. The channel itself is a fixed number
            // of real ticks and deliberately ignores both chant_time_multiplier and charge_speed.
            context.pipelineSetChannelLength(properties.chantTicks());
            double warmup = properties.warmupTicks() * multiplier(caster, "chant_time_multiplier");
            context.pipelineSetChantLength(warmup);
            context.pipelineSetChannelWarmup(warmup > 0);
            if (warmup <= 0) context.pipelineEnterChannel();
        } else {
            double length = mode == CastMode.CHARGE_HOLD && value.timedCharge() ? properties.chantTicks()
                    : properties.chantTicks() * multiplier(caster, "chant_time_multiplier");
            context.pipelineSetChantLength(length);
            context.pipelineSetChannelLength(length);
            // A legacy continuous cast is already in its channel phase, retaining its previous speed and duration
            // modifiers. Non-channel casts do not expose a channel phase.
            if (mode == CastMode.CONTINUOUS) context.pipelineSetChannelWarmup(false);
            else context.pipelineSetChanneling(false);
        }
        context.pipelineSetLevel(spellLevel);
        // Capture the server-authoritative per-spell form before any spell hook runs.
        context.pipelineSetForm(SpellForms.clamp(value, data.formIndex(key(spell))));
        TargetRule rule = value.targetRule(context.formIndex());
        var targeting = rule.targeting();

        SpellTarget acquired = targeting.kind() == SpellTarget.Kind.SELF ? SpellTarget.SELF : options.target();
        if (acquired == null && rule.selector() != null) acquired = rule.selector().select(context);
        if (acquired == null) acquired = TargetSelector.acquire(caster, targeting);
        context.setTarget(acquired);
        if (options.fixedAim() || options.aimPoint() != null) {
            var point = options.aimPoint() != null ? options.aimPoint() : acquired.position(caster.level()).orElseGet(
                    () -> TargetSelector.aimPoint(caster, Math.max(1, targeting.range()), targeting.filter()));
            context.pipelineSetAim(point, options.aimYaw());
        }
        var targetFailure = requestTargetFailure(caster, targeting, acquired, options.fixedAim());
        if (targetFailure.isPresent()) return CastResult.fail(targetFailure.get());

        if (spendsMana(context) && Mana.get(caster) + 1e-9 < effectiveManaCost(context))
            return CastResult.fail(CastFailure.NOT_ENOUGH_MANA);
        CastResult own = value.checkPreCast(context);
        if (!own.succeeded()) return own;
        if (NeoForge.EVENT_BUS.post(new SpellEvent.PreCast(context)).isCanceled())
            return CastResult.fail(CastFailure.EVENT_CANCELLED);

        if (mode == CastMode.CHANT_RELEASE && value.skipChant(context)) context.pipelineSetChantLength(0);
        boolean skipChannel = mode == CastMode.CONTINUOUS && value.resolveWithoutChannel(context);
        if (skipChannel) {
            context.pipelineSetChantLength(0);
            context.pipelineSetChanneling(false);
        } else if (mode == CastMode.CONTINUOUS && value.fixedChannelTicks()) {
            int ticks = Math.max(0, value.channelTicks(context));
            context.pipelineSetChannelLength(ticks);
            if (context.channeling()) context.pipelineSetChantLength(ticks);
        }
        if (mode == CastMode.CHARGE_HOLD && value.prepayCharge() && spendsMana(context)
                && !Mana.consume(caster, effectiveManaCost(context))) return CastResult.fail(CastFailure.NOT_ENOUGH_MANA);
        if (accepted != null) accepted.run();
        if (interleavedHead(context, data) != null) {
            if (mode == CastMode.CHANT_RELEASE || mode == CastMode.CHARGE_HOLD) context.pipelineSetChantLength(0);
            else if (hasWarmup && context.channelWarmup()) context.pipelineEnterChannel();
        }

        // A chant shortened to nothing by chant_time_multiplier = 0 resolves on the spot like an instant spell.
        boolean immediate = mode == CastMode.INSTANT || skipChannel
                || (context.chantLength() <= 0 && (mode == CastMode.CHANT_RELEASE || mode == CastMode.CHARGE_HOLD));
        if (immediate) {
            data.active = context;
            NeoForge.EVENT_BUS.post(new SpellEvent.Started(context));
            safe(context, () -> value.onChantStart(context));
            if (!context.ended() && resolve(context)) end(context, CastEndReason.COMPLETED);
            return CastResult.success();
        }

        data.active = context;
        NeoForge.EVENT_BUS.post(new SpellEvent.Started(context));
        context.pipelineSetSpeed((context.channeling() && (hasWarmup || value.fixedChannelTicks()))
                || (mode == CastMode.CHARGE_HOLD && value.timedCharge()) ? 1 : chantSpeed(caster));
        applySlow(caster, context.channeling() ? properties.channelInterrupt().movementSlow()
                : properties.interrupt().movementSlow());
        safe(context, () -> value.onChantStart(context));
        if (!context.ended() && mode == CastMode.CONTINUOUS && !hasWarmup && value.resolveAtChannelStart()) {
            context.pipelineSetNextResolveAt(properties.resolveInterval());
            if (!resolve(context)) return CastResult.success();
        }
        if (!context.ended()) {
            SpellPresentation.phase(context, com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellPhase.CHANT_START);
            SpellNetwork.sendMarker(caster, context);
            sync(caster);
            if (hasWarmup && context.channeling()) {
                // A zero chant-time multiplier removes the opening chant, not the whole channel.
                context.pipelineSetNextResolveAt(properties.resolveInterval());
                resolve(context);
            }
        }
        return CastResult.success();
    }

    @Nullable
    private static Spell interleavedHead(SpellCastContext context, SpellCasterData data) {
        var state = data.chain;
        if (context.chain() != null || state == null || !allowsOtherSpells(state)
                || now(context.caster()) < state.earliest || now(context.caster()) > state.deadline) return null;
        var chain = Spells.CHAIN_REGISTRY.get(state.chainId);
        if (chain == null) return null;
        Spell head = chain.head().spell().value();
        return head.canInterleave(context, state.segments) ? head : null;
    }

    /** Called every server tick for entities with spell data. */
    static void tick(LivingEntity caster, SpellCasterData data) {
        tickCharges(caster, data);
        SpellCastContext context = data.active;
        if (context != null && !context.ended()) tickChant(context);
        SpellCasterData.ChainState chain = data.chain;
        // A MANUAL window keeps running while another spell chants; an AUTO step waits for the caster to be free.
        if (chain != null && !chain.casting) tickChainWait(caster, data, chain);
        if (data.companion != null && now(caster) > data.companion.deadline)
            finishChain(caster, data, data.companion, SpellChainEndEvent.Reason.TIMEOUT);
        if (caster.tickCount % 20 == 0) pruneCooldowns(caster, data);
    }

    private static void tickChant(SpellCastContext context) {
        LivingEntity caster = context.caster();
        var props = context.properties();
        var rules = context.channelWarmup() ? props.interrupt()
                : context.channeling() ? props.channelInterrupt() : props.interrupt();
        if (rules.interruptOnMove()) {
            double dx = caster.getX() - context.startPosition().x, dz = caster.getZ() - context.startPosition().z;
            if (dx * dx + dz * dz > rules.moveTolerance() * rules.moveTolerance()) {
                end(context, CastEndReason.INTERRUPTED_MOVEMENT);
                return;
            }
        }
        TargetingSpec targeting = context.spell().targetRule(context.formIndex()).targeting();
        if (targeting.keepLocked() ? TargetSelector.validate(caster, targeting, context.target(), true).isPresent()
                : TargetSelector.lockBlocked(caster, context.target())) {
            end(context, CastEndReason.INTERRUPTED_TARGET);
            return;
        }
        boolean keep;
        try {
            keep = context.spell().canContinue(context);
        } catch (RuntimeException error) {
            LOGGER.error("Spell {} canContinue failed", context.spell(), error);
            keep = false;
        }
        if (!keep || NeoForge.EVENT_BUS.post(new SpellEvent.ChantTick(context)).isCanceled()) {
            end(context, CastEndReason.INTERRUPTED_CONDITION);
            return;
        }

        double previousSpeed = context.speed();
        boolean fixedChannel = props.mode() == CastMode.CONTINUOUS && context.channeling()
                && (props.warmupTicks() > 0 || context.spell().fixedChannelTicks());
        boolean timedCharge = props.mode() == CastMode.CHARGE_HOLD && context.spell().timedCharge();
        double speed = fixedChannel || timedCharge ? 1 : chantSpeed(caster);
        double before = context.progress();
        context.pipelineAdvance(speed);
        double length = context.chantLength();
        if (props.mode() == CastMode.CHARGE_HOLD && context.progress() > length) {
            // Hold at full charge: keep the value bounded rather than growing forever.
            context.pipelineAdvance(length - context.progress());
            context.pipelineSetSpeed(before >= length ? 0 : speed);
        }
        safe(context, () -> context.spell().onChantTick(context));
        if (context.ended()) return;
        SpellPresentation.chantTick(context);

        switch (props.mode()) {
            case CHARGE_HOLD -> {
                if (timedCharge && context.progress() >= length) {
                    if (resolve(context)) end(context, CastEndReason.COMPLETED);
                    return;
                }
            }
            case CHANT_RELEASE -> {
                if (context.progress() + 1e-9 >= length) {
                    if (resolve(context)) end(context, CastEndReason.COMPLETED);
                    return;
                }
            }
            case CONTINUOUS -> {
                if (context.channelWarmup() && context.progress() + 1e-9 >= length) {
                    context.pipelineEnterChannel();
                    removeSlow(caster);
                    applySlow(caster, props.channelInterrupt().movementSlow());
                    SpellNetwork.sendMarker(caster, context);
                    length = context.chantLength();
                }
                if (context.channelWarmup()) break;
                int resolves = 0;
                while (!context.ended() && context.progress() + 1e-9 >= context.pipelineNextResolveAt()
                        && (props.warmupTicks() == 0 || length <= 0 || context.pipelineNextResolveAt() < length)
                        && resolves++ < MAX_RESOLVES_PER_TICK) {
                    context.pipelineSetNextResolveAt(context.pipelineNextResolveAt() + props.resolveInterval());
                    if (!resolve(context)) return;
                }
                if (context.ended()) return;
                if (context.pipelineNextResolveAt() < context.progress()) {
                    // Speed beyond the per-tick budget drops the excess instead of accumulating a backlog.
                    context.pipelineSetNextResolveAt(Math.ceil(context.progress() / props.resolveInterval()) * props.resolveInterval());
                }
                if (length > 0 && context.progress() + 1e-9 >= length) {
                    end(context, CastEndReason.COMPLETED);
                    return;
                }
            }
            default -> {}
        }
        if (Math.abs(context.speed() - previousSpeed) > 1e-6) SpellNetwork.sendMarker(caster, context);
    }

    /** Spends mana and runs the effect. Returns false when the cast ended (mana, event or failure). */
    private static boolean resolve(SpellCastContext context) {
        // Release and instant casts can bypass the next chant tick. Recheck before charging the caster.
        if (TargetSelector.lockBlocked(context.caster(), context.target())) {
            end(context, CastEndReason.INTERRUPTED_TARGET);
            return false;
        }
        Spell spell = context.spell();
        double cost;
        try {
            cost = context.properties().mode() == CastMode.CHARGE_HOLD && spell.prepayCharge()
                    ? 0 : effectiveManaCost(context);
        } catch (RuntimeException error) {
            LOGGER.error("Spell {} manaCost failed", spell, error);
            end(context, CastEndReason.INTERRUPTED_CONDITION);
            return false;
        }
        var event = NeoForge.EVENT_BUS.post(new SpellEvent.Resolve(context, Math.max(0, cost)));
        if (event.isCanceled()) {
            end(context, CastEndReason.INTERRUPTED_CONDITION);
            return false;
        }
        if (spendsMana(context)) {
            double extra = spell.spendRemainingMana() ? Math.max(0, Mana.get(context.caster()) - event.manaCost()) : 0;
            if (!Mana.consume(context.caster(), event.manaCost() + extra)) {
                end(context, CastEndReason.INTERRUPTED_MANA);
                return false;
            }
            context.pipelineSetExtraManaSpent(extra);
        }
        // One layer per cast (or whole chain), at its first actual effect. A failed/early chant costs no layer.
        if (context.resolveCount() == 0 && context.source().respectsCooldown()) {
            var data = SpellAttachments.data(context.caster());
            if (context.chain() == null || (data.chain != null && !data.chain.chargeConsumed)) {
                consumeCharge(context);
                if (context.chain() != null && data.chain != null) data.chain.chargeConsumed = true;
            }
        }
        context.pipelineResolved();
        var data = SpellAttachments.data(context.caster());
        var waiting = data.chain;
        Spell interleaved = interleavedHead(context, data);
        if (interleaved != null && waiting != null && interleaved.onInterleavedResolve(context, waiting.segments)
                && data.chain == waiting) {
            var waitingChain = Spells.CHAIN_REGISTRY.getHolder(waiting.chainId).orElseThrow();
            advanceChain(context.caster(), data, waitingChain, waiting);
            sync(context.caster());
        }
        safe(context, () -> spell.onResolve(context));
        NeoForge.EVENT_BUS.post(new SpellEvent.Resolved(context));
        SpellPresentation.phase(context, com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellPhase.RESOLVE);
        // Instant casts have no chant marker; their indicators flash once per resolve instead.
        if (context.properties().mode() == CastMode.INSTANT && !spell.targetRule(context.formIndex()).indicators().isEmpty())
            SpellNetwork.sendIndicatorFlash(context.caster(), context);
        return !context.ended();
    }

    /** Ends a cast exactly once: cleanup, cooldown and chain progression. */
    public static void end(SpellCastContext context, CastEndReason reason) {
        if (context.ended()) return;
        context.pipelineEnd();
        LivingEntity caster = context.caster();
        SpellCasterData data = SpellAttachments.data(caster);
        if (data.active == context) data.active = null;
        removeSlow(caster);
        try {
            context.spell().onComplete(context, reason);
        } catch (RuntimeException error) {
            LOGGER.error("Spell {} onComplete failed", context.spell(), error);
        }
        SpellPresentation.end(context, reason);
        NeoForge.EVENT_BUS.post(new SpellEvent.End(context, reason));
        if (context.properties().mode() != CastMode.INSTANT) SpellNetwork.sendMarkerEnd(caster, context.castId());

        boolean tookEffect = context.resolveCount() > 0;
        SpellCasterData.ChainState chain = data.chain;
        if (context.chain() != null && chain != null && chain.casting && chain.sessionId.equals(context.sessionId())) {
            chain.casting = false;
            if ((reason == CastEndReason.LOGOUT || reason == CastEndReason.UNLOADED) && caster instanceof Player) {
                // The pending chain is persisted; this node is retried when the caster returns.
            } else if (!tookEffect || reason == CastEndReason.CANCELLED || reason.ordinal() >= CastEndReason.DEATH.ordinal()) {
                // A channel may already have resolved before interruption; that segment still earns chain cooldown.
                if (tookEffect) chain.segments++;
                finishChain(caster, data, tookEffect ? SpellChainEndEvent.Reason.INTERRUPTED : chainEndFor(reason));
            } else if (reason == CastEndReason.COMPLETED && context.finishesChain()) {
                chain.segments++;
                finishChain(caster, data, SpellChainEndEvent.Reason.COMPLETED);
            } else {
                advanceChain(caster, data, context.chain().chain(), chain);
            }
            if (data.chain == chain && data.companion != null && waitingEmergencyChain(data.companion)) {
                data.chain = data.companion;
                data.companion = chain;
            }
        } else if (context.chain() == null && tookEffect && context.source().respectsCooldown()
                && !context.properties().hasCharges()) {
            applyCooldown(caster, data, data.spellCooldowns, key(context.spellHolder()),
                    scaledTicks(context.spell().cooldownTicks(context), multiplier(caster, "cooldown_multiplier")));
        }
        sync(caster);
    }

    private static void advanceChain(LivingEntity caster, SpellCasterData data, Holder<SpellChain> chainHolder,
                                     SpellCasterData.ChainState state) {
        SpellChain chain = chainHolder.value();
        state.segments++;
        int next = chain.node(state.node).next();
        if (next == SpellChain.END) {
            finishChain(caster, data, SpellChainEndEvent.Reason.COMPLETED);
            return;
        }
        if (state.segments >= chain.maxSegments()) {
            finishChain(caster, data, SpellChainEndEvent.Reason.SEGMENT_LIMIT);
            return;
        }
        state.node = next;
        state.deadline = now(caster) + chain.node(next).ticks();
        state.earliest = now(caster) + chain.node(next).minTicks();
        if (chain.node(next).advance() == SpellChain.Advance.AUTO && chain.node(next).ticks() == 0) {
            CastResult result = castNode(caster, data, chainHolder, state, null);
            if (!result.succeeded() && data.chain == state) finishChain(caster, data, SpellChainEndEvent.Reason.INTERRUPTED);
        }
    }

    private static void tickChainWait(LivingEntity caster, SpellCasterData data, SpellCasterData.ChainState state) {
        var holder = Spells.CHAIN_REGISTRY.getHolder(state.chainId);
        if (holder.isEmpty() || state.node < 0 || state.node >= holder.get().value().nodes().size()) {
            data.chain = null;
            sync(caster);
            return;
        }
        SpellChain.Node node = holder.get().value().node(state.node);
        long now = now(caster);
        if (node.advance() == SpellChain.Advance.AUTO) {
            if (now >= state.deadline && data.active == null) {
                CastResult result = castNode(caster, data, holder.get(), state, null);
                if (!result.succeeded() && data.chain == state) finishChain(caster, data, SpellChainEndEvent.Reason.INTERRUPTED);
            }
        } else if (now > state.deadline) {
            finishChain(caster, data, SpellChainEndEvent.Reason.TIMEOUT);
        }
    }

    static void finishChain(LivingEntity caster, SpellCasterData data, SpellChainEndEvent.Reason reason) {
        finishChain(caster, data, data.chain, reason);
    }

    private static void finishChain(LivingEntity caster, SpellCasterData data, SpellCasterData.ChainState state, SpellChainEndEvent.Reason reason) {
        if (state == null) return;
        if (state == data.chain) data.chain = data.companion;
        data.companion = null;
        var holder = Spells.CHAIN_REGISTRY.getHolder(state.chainId);
        if (holder.isPresent()) {
            SpellChain chain = holder.get().value();
            if (state.segments > 0 && state.source.respectsCooldown() && !chain.head().spell().value().properties().hasCharges()) {
                int cooldown = scaledTicks(chain.effectiveCooldown(), multiplier(caster, "cooldown_multiplier"));
                applyCooldown(caster, data, data.chainCooldowns, state.chainId, cooldown);
                applyCooldown(caster, data, data.spellCooldowns, key(chain.head().spell()), cooldown);
            }
            NeoForge.EVENT_BUS.post(new SpellChainEndEvent(caster, holder.get(), state.segments, reason));
        }
        sync(caster);
    }

    // ---------------------------------------------------------------- interruption hooks

    static void onDamaged(LivingEntity entity, float amount) {
        if (amount <= 0) return;
        // Lethal damage is reported as DEATH by the death hook; critical-health survivors are still interrupted.
        if (entity.isDeadOrDying() && !com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality.isCritical(entity)) return;
        SpellCasterData data = SpellAttachments.existing(entity);
        if (data != null && data.active != null) {
            var active = data.active;
            var rules = active.channelWarmup() ? active.properties().interrupt()
                    : active.channeling() ? active.properties().channelInterrupt() : active.properties().interrupt();
            if (rules.interruptOnDamage()) end(active, CastEndReason.INTERRUPTED_DAMAGE);
        }
    }

    // ---------------------------------------------------------------- helpers

    private static SpellChainEndEvent.Reason chainEndFor(CastEndReason reason) {
        return reason == CastEndReason.CANCELLED ? SpellChainEndEvent.Reason.CANCELLED : SpellChainEndEvent.Reason.INTERRUPTED;
    }

    private static boolean validCaster(LivingEntity caster) {
        return !caster.level().isClientSide && caster.isAlive() && !caster.isRemoved() && !caster.isSpectator()
                && !com.xxttcrystal.cube_tale_magic_lib.api.effect.PlayerRescue.downed(caster);
    }

    private static boolean spendsMana(SpellCastContext context) {
        return context.caster() instanceof Player ? shouldSpendMana(context.caster(), context.source()) : context.consumesMana();
    }

    private static boolean shouldSpendMana(LivingEntity caster, CastSource source) {
        if (caster instanceof Player player) return source.consumesMana() && !player.getAbilities().instabuild;
        return Mana.isEnabled(caster) && (source.consumesMana() || source == CastSource.MOB);
    }

    /**
     * Mana spent by one resolve: the spell's cost x {@code mana_cost_multiplier}. Segments after the head of an
     * {@link SpellChain#upfrontMana() upfront} chain cost nothing; the head already paid for the whole chain.
     */
    public static double effectiveManaCost(SpellCastContext context) {
        var link = context.chain();
        if (link != null && link.segment() > 0 && link.chain().value().upfrontMana()) return 0;
        return context.spell().manaCost(context) * multiplier(context.caster(), "mana_cost_multiplier");
    }

    /** A 0..INT_MAX multiplier attribute, falling back to 1 when absent or not finite. */
    public static double multiplier(LivingEntity entity, String path) {
        if (entity.getAttribute(ModAttributes.get(path)) == null) return 1;
        double value = ModAttributes.value(entity, path);
        return Double.isFinite(value) ? Math.max(0, value) : 1;
    }

    /** Rounds a scaled tick count to the nearest tick, saturating at {@link Integer#MAX_VALUE}. */
    public static int scaledTicks(int ticks, double multiplier) {
        double scaled = Math.round(ticks * multiplier);
        return scaled >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.max(0, scaled);
    }

    private static double chantSpeed(LivingEntity caster) {
        double value = ModAttributes.value(caster, "charge_speed");
        return Double.isFinite(value) ? Math.max(0, value) : 1;
    }

    private static void applySlow(LivingEntity caster, double slow) {
        AttributeInstance speed = caster.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        speed.removeModifier(CHANT_SLOW_ID);
        if (slow > 0) speed.addTransientModifier(new AttributeModifier(CHANT_SLOW_ID, -slow,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    private static void removeSlow(LivingEntity caster) {
        AttributeInstance speed = caster.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(CHANT_SLOW_ID);
    }

    static long now(Entity entity) { return entity.level().getGameTime(); }

    private static int ticksUntil(long expiry, long now) {
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE, expiry - now));
    }

    /** Arithmetic catch-up also handles unloaded entities and players returning to a running world. */
    private static void updateCharge(SpellCasterData.ChargeState state, int max, long now) {
        int previous = Math.max(0, Math.min(max, state.current));
        state.current = recoveredCharges(state, max, now);
        state.nextRecharge += (long) (state.current - previous) * state.rechargeTicks;
    }

    private static int recoveredCharges(SpellCasterData.ChargeState state, int max, long now) {
        int current = Math.max(0, Math.min(max, state.current));
        if (current >= max || state.rechargeTicks <= 0) return max;
        if (state.nextRecharge > now) return current;
        long recovered = Math.min((long) max - current, 1 + (now - state.nextRecharge) / state.rechargeTicks);
        return current + (int) recovered;
    }

    private static void consumeCharge(SpellCastContext context) {
        var head = context.chain() == null ? context.spellHolder() : context.chain().chain().value().head().spell();
        var props = head.value().properties();
        if (!props.hasCharges()) return;
        LivingEntity caster = context.caster();
        SpellCasterData data = SpellAttachments.data(caster);
        long now = now(caster);
        var state = data.charges.computeIfAbsent(key(head), id -> {
            var fresh = new SpellCasterData.ChargeState();
            fresh.current = props.maxCharges();
            return fresh;
        });
        updateCharge(state, props.maxCharges(), now);
        if (state.current == props.maxCharges()) {
            int base = context.chain() == null ? context.spell().cooldownTicks(context)
                    : context.chain().chain().value().effectiveCooldown();
            state.rechargeTicks = scaledTicks(base, multiplier(caster, "cooldown_multiplier"));
            state.nextRecharge = now + state.rechargeTicks;
        }
        state.current = Math.max(0, state.current - 1);
        state.intervalTicks = props.castIntervalTicks();
        state.intervalUntil = now + state.intervalTicks;
        updateCharge(state, props.maxCharges(), now);
        sync(caster);
    }

    private static void tickCharges(LivingEntity caster, SpellCasterData data) {
        if (data.charges.isEmpty()) return;
        boolean changed = false;
        var iterator = data.charges.entrySet().iterator();
        long now = now(caster);
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Spell spell = Spells.REGISTRY.get(entry.getKey());
            if (spell == null || !spell.properties().hasCharges()) {
                iterator.remove();
                changed = true;
                continue;
            }
            var state = entry.getValue();
            int previous = state.current;
            updateCharge(state, spell.properties().maxCharges(), now);
            changed |= previous != state.current;
            if (state.current == spell.properties().maxCharges() && state.intervalUntil <= now) {
                iterator.remove();
                changed = true;
            }
        }
        if (changed) sync(caster);
    }

    private static int remaining(LivingEntity caster, java.util.Map<ResourceLocation, Long> cooldowns, ResourceLocation id) {
        Long expiry = cooldowns.get(id);
        return expiry == null ? 0 : (int) Math.max(0, Math.min(Integer.MAX_VALUE, expiry - now(caster)));
    }

    private static void applyCooldown(LivingEntity caster, SpellCasterData data, java.util.Map<ResourceLocation, Long> target,
                                      ResourceLocation id, int ticks) {
        if (ticks <= 0) {
            target.remove(id);
            return;
        }
        target.put(id, now(caster) + ticks);
        data.cooldownTotals.put(id, ticks);
    }

    private static void pruneCooldowns(LivingEntity caster, SpellCasterData data) {
        long now = now(caster);
        boolean changed = data.spellCooldowns.values().removeIf(expiry -> expiry <= now)
                | data.chainCooldowns.values().removeIf(expiry -> expiry <= now);
        if (changed) {
            data.cooldownTotals.keySet().removeIf(id -> !data.spellCooldowns.containsKey(id) && !data.chainCooldowns.containsKey(id));
            sync(caster);
        }
    }

    static void sync(LivingEntity caster) {
        if (caster instanceof ServerPlayer player && player.connection != null) SpellNetwork.sendState(player);
    }

    private static void safe(SpellCastContext context, Runnable hook) {
        try {
            hook.run();
        } catch (RuntimeException error) {
            LOGGER.error("Spell {} hook failed", context.spell(), error);
            end(context, CastEndReason.INTERRUPTED_CONDITION);
        }
    }

    static ResourceLocation key(Holder<Spell> spell) {
        ResourceLocation id = Spells.REGISTRY.getKey(spell.value());
        if (id == null) throw new IllegalArgumentException("Unregistered spell " + spell);
        // Forms deliberately share this key: cooldowns are per registered spell, while the selected
        // form is persisted independently in SpellCasterData.
        return SpellResourceIds.cooldownKey(id);
    }

    static ResourceLocation chainKey(Holder<SpellChain> chain) {
        ResourceLocation id = Spells.CHAIN_REGISTRY.getKey(chain.value());
        if (id == null) throw new IllegalArgumentException("Unregistered spell chain " + chain);
        return id;
    }
}
