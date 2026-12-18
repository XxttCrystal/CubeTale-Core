package com.xxttcrystal.cube_tale_magic_lib.spell.ai;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.*;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.*;
import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.*;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** One server-owned decision maker. Goal and explicit Brain adapters share this implementation. */
public final class SpellAiController implements SpellAiContext.RecentEvents {
    private final LivingEntity caster;
    private final ResourceLocation profileId;
    private final SpellAiProfile profile;
    @Nullable private final SpellAiProfile.Combat combat;
    @Nullable private final SpellAiMovementController movement;
    private final Map<ResourceLocation, Long> attackReadyAt = new HashMap<>();
    @Nullable private SpellAiAction.Session activeAction;
    @Nullable private LivingEntity actionTarget;
    @Nullable private Candidate positioning;
    @Nullable private Path legacyPath;
    private boolean preparedInterrupt;
    private long preparedAt = Long.MIN_VALUE;
    private int visibleTicks;
    @Nullable private UUID movementTarget;
    private SpellAiMovementController.Mode movementMode = SpellAiMovementController.Mode.HOLD;
    private String movementDetail = "hold";
    private final Deque<SpellAiSignal<?>> events = new ArrayDeque<>();
    private final Map<ResourceLocation, Long> backoff = new HashMap<>();
    private final Map<ResourceLocation, String> failures = new HashMap<>();
    private final Map<ResourceLocation, String> reasons = new LinkedHashMap<>();
    private SpellAiPerception perception = new SpellAiPerception(List.of(), null);
    private List<Candidate> prepared = List.of();
    private long nextDecision, observed = Long.MIN_VALUE, lastPerception = Long.MIN_VALUE;
    private long eventVersion, preparedVersion, acted = Long.MIN_VALUE;
    @Nullable private UUID lastTarget;
    @Nullable private SpellAiProfile.Behavior action;
    @Nullable private CastControl control;
    @Nullable private Vec3 lockedAim;
    private boolean wake = true;

    private record Candidate(SpellAiProfile.Behavior behavior, @Nullable LivingEntity target, CastOptions options,
                             @Nullable Holder<Spell> spell, @Nullable Holder<SpellChain> chain, boolean approach, @Nullable SpellAiAction generic,
                             @Nullable SpellAiAction.Context context) {}

    public SpellAiController(LivingEntity caster, ResourceLocation profileId, SpellAiProfile profile) {
        this(caster, profileId, profile, null);
    }
    public SpellAiController(LivingEntity caster, ResourceLocation profileId, SpellAiProfile profile,
                             @Nullable SpellAiMovementController.Factory factory) {
        this.caster = Objects.requireNonNull(caster);
        this.profileId = Objects.requireNonNull(profileId);
        this.profile = Objects.requireNonNull(profile);
        combat = profile.combat().orElse(null);
        movement = combat == null ? null : factory != null ? Objects.requireNonNull(factory.create(caster))
                : caster instanceof Mob mob ? new GroundSpellAiMovement(mob) : null;
    }
    public ResourceLocation profileId() { return profileId; }
    public SpellAiProfile profile() { return profile; }
    public String phase() { return activeAction != null ? activeAction.phase() : control != null ? "spell" : "idle"; }
    public String movementDetail() { return movementDetail; }
    public Map<ResourceLocation, Long> attackCooldowns() {
        var result = new LinkedHashMap<ResourceLocation, Long>();
        attackReadyAt.forEach((id, tick) -> { if (tick > now()) result.put(id, tick - now()); });
        return Map.copyOf(result);
    }
    public Optional<ResourceLocation> action() { return Optional.ofNullable(action).map(SpellAiProfile.Behavior::id); }
    public Map<ResourceLocation, String> reasons() { return Map.copyOf(reasons); }
    public Optional<CastControl> control() { return Optional.ofNullable(control); }

    /** Signals only wake the next decision; listeners never invoke a cast recursively. */
    public <T> void signal(SpellAiEventType<T> type, T payload, @Nullable UUID related) {
        events.addLast(new SpellAiSignal<>(type, payload, now(), related));
        while (events.size() > 64) events.removeFirst();
        eventVersion++;
        wake = true;
    }
    @Override public boolean has(ResourceLocation type, int ticks, @Nullable LivingEntity related) {
        return events.stream().anyMatch(e -> SpellAiTypes.EVENT_REGISTRY.getKey(e.type()).equals(type)
                && now() - e.gameTime() <= ticks && (related == null || related.getUUID().equals(e.related())));
    }
    @Override public List<SpellAiSignal<?>> recent(ResourceLocation type, int ticks) {
        return events.stream().filter(e -> type.equals(SpellAiTypes.EVENT_REGISTRY.getKey(e.type()))
                && now() - e.gameTime() <= ticks).toList();
    }

    /** Called by the automatic attachment even while another Goal owns movement. No world mutation. */
    public void observe() {
        if (observed == now()) return;
        observed = now();
        events.removeIf(e -> now() - e.gameTime() > 12000);
        LivingEntity target = select(SpellAiProfile.TargetSelector.CURRENT_TARGET);
        UUID targetId = target == null ? null : target.getUUID();
        if (!Objects.equals(targetId, lastTarget)) {
            if (lastTarget != null) signal(SpellAiTypes.TARGET_LOST.get(), net.minecraft.util.Unit.INSTANCE, lastTarget);
            if (targetId != null) signal(SpellAiTypes.TARGET_ACQUIRED.get(), net.minecraft.util.Unit.INSTANCE, targetId);
            lastTarget = targetId;
        }
        if (lastPerception == Long.MIN_VALUE || now() - lastPerception >= 2) {
            boolean threats = profile.behaviors().stream().anyMatch(b -> b.category() == SpellAiProfile.Category.DODGE
                    || b.category() == SpellAiProfile.Category.DEFENSE || b.category() == SpellAiProfile.Category.SELF_DEFENSE);
            perception = SpellAiPerception.capture(caster, profile.perceptionRange(), threats);
            lastPerception = now();
            if (perception.threat() != null) signal(SpellAiTypes.PROJECTILE_THREAT.get(), net.minecraft.util.Unit.INSTANCE,
                    perception.threat().projectile().getOwner() == null ? null : perception.threat().projectile().getOwner().getUUID());
        }
        if (control != null && !control.isActive(caster)) { control = null; finishAction(); lockedAim = null; }
    }

    /** Goal acquisition may evaluate candidates, but never starts or cancels a cast. */
    public boolean wantsControl() {
        if (com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions.stunned(caster)) return false;
        observe();
        if (control != null || activeAction != null) return true;
        prepare(false);
        return !prepared.isEmpty() || positioning != null || idleMovementBehavior() != null;
    }

    /** Invoke once each server tick from a Goal, or explicitly from a Brain behavior. */
    public void tick() {
        if (caster.level().isClientSide || !caster.isAlive()
                || com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions.stunned(caster)) {
            stop();
            return;
        }
        if (acted == now()) return;
        acted = now();
        if (actionTarget != null && !TargetSelector.canLock(caster, actionTarget)) {
            stop();
            return;
        }
        observe();
        if (activeAction != null && (SpellCaster.isCasting(caster) || SpellCaster.chainStatus(caster).isPresent())) {
            finishAction();
            stopMovement();
            return;
        }
        if (control != null || activeAction != null) {
            if (action != null && action.interruptible()) {
                prepare(true);
                if (!prepared.isEmpty()) {
                    if (control != null) control.cancel(caster);
                    control = null;
                    lockedAim = null;
                    finishAction();
                    stopMovement();
                    startPrepared();
                    return;
                }
            }
            if (control != null) driveCast();
            if (activeAction != null) driveAction();
            return;
        }
        prepare(false);
        startPrepared();
    }

    /** Releases controls and cancels only this controller's session, including a waiting chain. */
    public void stop() {
        if (control != null) control.cancel(caster);
        control = null;
        lockedAim = null;
        prepared = List.of();
        positioning = null;
        finishAction();
        stopMovement();
    }

    private void driveCast() {
        if (combat == null && caster instanceof Mob mob) mob.getNavigation().stop();
        SpellCastContext cast = SpellCaster.activeCast(caster).filter(c -> c.sessionId().equals(control.sessionId())).orElse(null);
        if (cast != null) {
            lockedAim = cast.fixedAimPoint();
            face(lockedAim);
            if (combat != null) {
                var props = cast.properties();
                var rules = cast.channeling() && !cast.channelWarmup() ? props.channelInterrupt() : props.interrupt();
                boolean laterLocksPosition = cast.channelWarmup() && props.channelInterrupt().interruptOnMove();
                if (action.castMovement() != SpellAiProfile.CastMovement.AUTO || rules.interruptOnMove() || laterLocksPosition
                        || actionTarget == null || actionTarget == caster || !actionTarget.isAlive()) stopMovement();
                else move(action, actionTarget, lockedAim, false);
            }
            if (cast.properties().mode() == CastMode.CHARGE_HOLD
                    && cast.charge() + 1e-9 >= Math.max(action.releaseCharge(), cast.properties().minCharge())) control.release(caster);
            else if (cast.properties().mode() == CastMode.CONTINUOUS && now() - cast.startTick() >= action.channelTicks()) control.release(caster);
        } else {
            if (combat != null) stopMovement();
            var status = SpellCaster.chainStatus(caster).orElse(null);
            if (status != null && !status.casting()) {
                var node = status.chain().value().node(status.node());
                int elapsed = node.ticks() - status.remainingTicks();
                if (node.advance() == SpellChain.Advance.MANUAL && elapsed >= Math.max(node.minTicks(), action.recastTicks().orElse(node.minTicks()))) {
                    // The pipeline retains the target identity and resamples fixed aim at each segment start.
                    var next = SpellCaster.castChainControlled(caster, status.chain(), CastSource.MOB, CastOptions.DEFAULT);
                    if (!next.succeeded()) { control.cancel(caster); backoff.put(action.id(), now() + 10); }
                }
            }
        }
        if (control != null && !control.isActive(caster)) { control = null; finishAction(); lockedAim = null; stopMovement(); }
    }

    private void prepare(boolean interrupt) {
        if (!wake && now() < nextDecision && preparedInterrupt == interrupt) return;
        preparedInterrupt = interrupt;
        preparedAt = now();
        wake = false; nextDecision = now() + profile.decisionInterval(); preparedVersion = eventVersion;
        reasons.clear();
        if (!interrupt && (SpellCaster.isCasting(caster) || SpellCaster.chainStatus(caster).isPresent())) {
            prepared = List.of(); return;
        }
        var candidates = new ArrayList<Candidate>();
        for (var behavior : profile.behaviors()) {
            if (interrupt && (action == null || !behavior.canInterrupt() || behavior.priority() <= action.priority())) continue;
            Candidate candidate = evaluate(behavior, interrupt);
            if (candidate != null) candidates.add(candidate);
        }
        prepared = candidates;
    }

    @Nullable private Candidate evaluate(SpellAiProfile.Behavior b, boolean interrupt) {
        if (b.weight() <= 0) { reasons.put(b.id(), "disabled"); return null; }
        if (backoff.getOrDefault(b.id(), 0L) > now()) { reasons.put(b.id(), "backoff: " + failures.getOrDefault(b.id(), "navigation")); return null; }
        LivingEntity target = select(b.target());
        Vec3 position = null;
        if (b.target() == SpellAiProfile.TargetSelector.APPROACH_POSITION && target != null)
            position = SpellAiPositions.approach(caster, target, Math.min(6, b.maxDistance())).orElse(null);
        if (b.target() == SpellAiProfile.TargetSelector.SAFE_DODGE_POSITION && perception.threat() != null)
            position = SpellAiPositions.evade(caster, perception.threat().projectile().getDeltaMovement(), Math.min(4, b.maxDistance())).orElse(null);
        if (target == null && position == null) { reasons.put(b.id(), "no target/safe position"); return null; }
        if (b.category() == SpellAiProfile.Category.ATTACK && target != null && (target == caster || SpellRelations.isAlly(caster, target)
                || combat != null && caster instanceof Mob mob && !MobRangedItems.valid(mob, target))) {
            reasons.put(b.id(), "allied target"); return null;
        }
        if (!b.condition().test(new SpellAiContext(caster, target, this, SpellRelations::isAlly))) { reasons.put(b.id(), "condition"); return null; }
        var generic = b.action().filter(value -> !(value instanceof SpellAiActions.Cast)).orElse(null);
        if (generic != null) {
            if (attackReadyAt.getOrDefault(b.id(), 0L) > now()) { reasons.put(b.id(), "attack cooldown"); return null; }
            var context = new SpellAiAction.Context(caster, target, position, b, Objects.requireNonNull(combat));
            var check = generic.check(context);
            double distance = target == null ? caster.position().distanceTo(position) : caster.distanceTo(target);
            boolean needsPosition = distance < b.minDistance() || distance > b.maxDistance()
                    || check.state() == SpellAiAction.Check.State.POSITION;
            if (check.state() == SpellAiAction.Check.State.UNAVAILABLE || needsPosition && (interrupt || target == null || target == caster || movement == null)) {
                reasons.put(b.id(), check.reason());
                return null;
            }
            reasons.put(b.id(), needsPosition ? "position: " + check.reason() : "eligible priority=" + b.priority() + " weight=" + b.weight());
            return new Candidate(b, target, null, null, null, needsPosition, generic, context);
        }
        Holder<Spell> spell = b.spellId().flatMap(id -> Spells.REGISTRY.getHolder(net.minecraft.resources.ResourceKey.create(Spells.REGISTRY_KEY, id))).orElse(null);
        Holder<SpellChain> chain = b.chainId().flatMap(id -> Spells.CHAIN_REGISTRY.getHolder(net.minecraft.resources.ResourceKey.create(Spells.CHAIN_REGISTRY_KEY, id))).orElse(null);
        if (spell == null && chain == null) { reasons.put(b.id(), "missing registry entry"); return null; }
        Spell head = spell != null ? spell.value() : chain.value().head().spell().value();
        SpellTarget selected = position != null ? new SpellTarget.PositionTarget(position)
                : target == caster && head.targetRule().targeting().kind() != SpellTarget.Kind.ENTITY ? SpellTarget.SELF : SpellTarget.EntityTarget.of(target);
        CastOptions options = CastOptions.DEFAULT.withTarget(selected).withLevel(b.level()).withFixedAim(true);
        if (position != null) options = options.withAim(position);
        CastResult readiness = spell != null ? SpellCaster.readiness(caster, spell, CastSource.MOB, options, interrupt)
                : SpellCaster.chainReadiness(caster, chain, CastSource.MOB, options, interrupt);
        double distance = target == null ? caster.position().distanceTo(position) : caster.distanceTo(target);
        boolean outside = distance < b.minDistance() || distance > b.maxDistance();
        boolean canApproach = !interrupt && target != null && target != caster && (combat == null ? caster instanceof Mob : movement != null);
        if (outside || !readiness.succeeded()) {
            boolean range = outside || readiness.failure() == CastFailure.TARGET_OUT_OF_RANGE || readiness.failure() == CastFailure.NO_LINE_OF_SIGHT;
            if (!canApproach || !range || (!readiness.succeeded() && readiness.failure() != CastFailure.TARGET_OUT_OF_RANGE && readiness.failure() != CastFailure.NO_LINE_OF_SIGHT)) {
                reasons.put(b.id(), outside ? "behavior distance" : readiness.failureReason().toString()); return null;
            }
            reasons.put(b.id(), "approach"); return new Candidate(b, target, options, spell, chain, true, null, null);
        }
        reasons.put(b.id(), "eligible priority=" + b.priority() + " weight=" + b.weight());
        return new Candidate(b, target, options, spell, chain, false, null, null);
    }

    private void startPrepared() {
        var remaining = new ArrayList<>(prepared);
        remaining.removeIf(c -> c.target() != null && !TargetSelector.canLock(caster, c.target()));
        prepared = List.of();
        List<Candidate> positions = combat == null ? List.of() : remaining.stream().filter(Candidate::approach).toList();
        if (combat != null) remaining.removeIf(Candidate::approach);
        while (!remaining.isEmpty()) {
            int priority = remaining.stream().mapToInt(c -> c.behavior().priority()).max().orElseThrow();
            var pool = remaining.stream().filter(c -> c.behavior().priority() == priority).toList();
            Candidate chosen = choose(pool);
            remaining.remove(chosen);
            if (chosen.approach()) {
                var mob = (Mob) caster;
                Vec3 point = chosen.target().position();
                if (caster.distanceTo(chosen.target()) < chosen.behavior().minDistance()) {
                    Vec3 away = caster.position().subtract(point).multiply(1, 0, 1).normalize();
                    point = caster.position().add(away.scale(chosen.behavior().minDistance() + 1));
                }
                face(chosen.target().getEyePosition());
                if (mob.getNavigation().moveTo(point.x, point.y, point.z, 1)) legacyPath = mob.getNavigation().getPath();
                else backoff.put(chosen.behavior().id(), now() + 10);
                nextDecision = Math.min(nextDecision, now() + 5);
                wake = true;
                return;
            }
            if (chosen.generic() != null) {
                if (chosen.target() != null && chosen.target() != caster) face(chosen.target().getEyePosition());
                stopMovement();
                var session = chosen.generic().start(chosen.context());
                if (session == null) { fail(chosen.behavior().id(), "action start rejected"); continue; }
                activeAction = session;
                action = chosen.behavior();
                actionTarget = chosen.target();
                positioning = null;
                consumeEvents();
                driveAction();
                return;
            }
            face(chosen.options().target().position(caster.level()).orElse(caster.getEyePosition()));
            if (combat != null) stopMovement();
            CastControl started = chosen.spell() != null ? SpellCaster.castControlled(caster, chosen.spell(), CastSource.MOB, chosen.options())
                    : SpellCaster.castChainControlled(caster, chosen.chain(), CastSource.MOB, chosen.options());
            if (started.succeeded()) {
                failures.remove(chosen.behavior().id());
                action = chosen.behavior();
                actionTarget = chosen.target();
                control = started.isActive(caster) ? started : null;
                if (control == null) { action = null; actionTarget = null; }
                consumeEvents();
                positioning = null;
                if (combat == null && caster instanceof Mob mob) { mob.getNavigation().stop(); legacyPath = null; }
                return;
            }
            reasons.put(chosen.behavior().id(), started.result().failureReason().toString());
            failures.put(chosen.behavior().id(), started.result().failureReason().toString());
            backoff.put(chosen.behavior().id(), now() + 10);
        }
        if (combat != null && !preparedInterrupt) position(positions);
    }

    private void driveAction() {
        if (actionTarget != null && (!actionTarget.isAlive() || actionTarget.level() != caster.level()
                || action.category() == SpellAiProfile.Category.ATTACK && caster instanceof Mob mob && !MobRangedItems.valid(mob, actionTarget))) {
            fail(action.id(), "lost target");
            finishAction();
            stopMovement();
            return;
        }
        var step = activeAction.tick();
        if (step == SpellAiAction.Session.Step.RUNNING) {
            if (actionTarget != null && actionTarget != caster) move(action, actionTarget, actionTarget.getEyePosition(), true);
            return;
        }
        if (step == SpellAiAction.Session.Step.COMPLETE) {
            int cooldown = action.action().map(SpellAiAction::cooldownTicks).orElse(20);
            attackReadyAt.put(action.id(), now() + Math.max(1, cooldown));
        } else fail(action.id(), "action interrupted");
        finishAction();
        stopMovement();
    }
    private void finishAction() {
        if (activeAction != null) activeAction.stop();
        activeAction = null;
        action = null;
        actionTarget = null;
        wake = true;
    }
    private void consumeEvents() {
        long keep = eventVersion - preparedVersion;
        while (events.size() > keep) events.removeFirst();
    }
    private void fail(ResourceLocation id, String reason) {
        reasons.put(id, reason);
        failures.put(id, reason);
        backoff.put(id, now() + 10);
    }
    private void position(List<Candidate> candidates) {
        if (SpellCaster.isCasting(caster) || SpellCaster.chainStatus(caster).isPresent()) { positioning = null; stopMovement(); return; }
        if (!candidates.isEmpty()) {
            int priority = candidates.stream().mapToInt(value -> value.behavior().priority()).max().orElseThrow();
            var pool = candidates.stream().filter(value -> value.behavior().priority() == priority).toList();
            Candidate previous = positioning;
            positioning = pool.stream().filter(value -> previous != null && value.behavior().id().equals(previous.behavior().id())
                    && value.target() == previous.target()).findFirst().orElseGet(() -> choose(pool));
        } else if (preparedAt == now()) positioning = null;
        if (positioning != null && positioning.target() != null && positioning.target().isAlive()
                && TargetSelector.canLock(caster, positioning.target())
                && positioning.target().level() == caster.level()
                && (positioning.behavior().target() != SpellAiProfile.TargetSelector.CURRENT_TARGET
                    && positioning.behavior().target() != SpellAiProfile.TargetSelector.APPROACH_POSITION
                    || positioning.target() == select(SpellAiProfile.TargetSelector.CURRENT_TARGET))
                && (positioning.behavior().category() != SpellAiProfile.Category.ATTACK || !(caster instanceof Mob mob)
                    || MobRangedItems.valid(mob, positioning.target()))) {
            var result = move(positioning.behavior(), positioning.target(), positioning.target().getEyePosition(), true);
            if (result == SpellAiMovementController.Result.BLOCKED) {
                fail(positioning.behavior().id(), "navigation blocked");
                positioning = null;
                wake = true;
            }
            return;
        }
        positioning = null;
        var idle = idleMovementBehavior();
        var target = select(SpellAiProfile.TargetSelector.CURRENT_TARGET);
        if (idle != null && target != null) move(idle, target, target.getEyePosition(), false);
        else stopMovement();
    }
    private Candidate choose(List<Candidate> candidates) {
        double roll = caster.getRandom().nextDouble() * candidates.stream().mapToDouble(value -> value.behavior().weight()).sum();
        for (var candidate : candidates) {
            roll -= candidate.behavior().weight();
            if (roll < 0) return candidate;
        }
        return candidates.getLast();
    }
    @Nullable private SpellAiProfile.Behavior idleMovementBehavior() {
        if (movement == null || !combat.strafe() || !(caster instanceof Mob mob)
                || SpellCaster.isCasting(caster) || SpellCaster.chainStatus(caster).isPresent()) return null;
        var target = mob.getTarget();
        if (!MobRangedItems.valid(mob, target) || !mob.getSensing().hasLineOfSight(target)) return null;
        return profile.behaviors().stream().filter(value -> value.weight() > 0 && value.category() == SpellAiProfile.Category.ATTACK
                && value.target() == SpellAiProfile.TargetSelector.CURRENT_TARGET && !(value.action().orElse(null) instanceof SpellAiActions.Melee)
                && caster.distanceTo(target) <= value.maxDistance()
                && (attackReadyAt.getOrDefault(value.id(), 0L) > now() || reasons.getOrDefault(value.id(), "").contains("COOLDOWN")))
                .max(Comparator.comparingInt(SpellAiProfile.Behavior::priority)).orElse(null);
    }
    private SpellAiMovementController.Result move(SpellAiProfile.Behavior behavior, LivingEntity target, @Nullable Vec3 look, boolean seeking) {
        if (movement == null) return SpellAiMovementController.Result.HOLDING;
        face(look);
        boolean visible = !(caster instanceof Mob mob) || mob.getSensing().hasLineOfSight(target);
        if (!target.getUUID().equals(movementTarget)) {
            visibleTicks = 0;
            movementTarget = target.getUUID();
            movementMode = SpellAiMovementController.Mode.HOLD;
        }
        visibleTicks = visible ? Math.min(5, visibleTicks + 1) : 0;
        double distance = caster.distanceTo(target);
        double min = behavior.minDistance(), max = behavior.maxDistance();
        var mode = SpellAiMovementController.Mode.HOLD;
        if (distance < min || movementMode == SpellAiMovementController.Mode.RETREAT && distance < Math.min(max, min + 0.5))
            mode = SpellAiMovementController.Mode.RETREAT;
        else if (!visible && seeking) mode = SpellAiMovementController.Mode.FIND_SIGHT;
        else if (distance > max || movementMode == SpellAiMovementController.Mode.APPROACH && distance > Math.max(min, max - 0.5))
            mode = SpellAiMovementController.Mode.APPROACH;
        else if (positioning != null && seeking) mode = SpellAiMovementController.Mode.APPROACH;
        else if (visibleTicks >= 5 && combat.strafe() && !(behavior.action().orElse(null) instanceof SpellAiActions.Melee))
            mode = SpellAiMovementController.Mode.STRAFE;
        movementMode = mode;
        var result = movement.apply(new SpellAiMovementController.Order(mode, target, min, max, combat.speed(), look));
        movementDetail = mode + " " + result + " distance=" + distance + " sight=" + visible;
        return result;
    }
    private void stopMovement() {
        if (movement != null) movement.stop();
        if (legacyPath != null && caster instanceof Mob mob && mob.getNavigation().getPath() == legacyPath)
            mob.getNavigation().stop();
        legacyPath = null;
        movementMode = SpellAiMovementController.Mode.HOLD;
        movementDetail = "hold";
    }

    @Nullable private LivingEntity select(SpellAiProfile.TargetSelector selector) {
        return switch (selector) {
            case SELF -> caster;
            case CURRENT_TARGET, APPROACH_POSITION -> caster instanceof Mob mob ? live(mob.getTarget()) : null;
            case NEAREST_ENEMY -> perception.nearby().stream().filter(e -> TargetSelector.canLock(caster, e)
                    && !SpellRelations.isAlly(caster, e)
                    && (!(caster instanceof Mob mob) || mob.canAttack(e))).findFirst().orElse(null);
            case NEAREST_ALLY -> perception.nearby().stream().filter(e -> SpellRelations.isAlly(caster, e)).findFirst().orElse(null);
            case LOWEST_HEALTH_ALLY -> perception.nearby().stream().filter(e -> SpellRelations.isAlly(caster, e))
                    .min(Comparator.comparingDouble(e -> Vitality.getLogicalHealth(e) / Math.max(1, e.getMaxHealth()))).orElse(null);
            case OWNER -> caster instanceof OwnableEntity ownable ? live(ownable.getOwner()) : null;
            case EVENT_SOURCE -> events.descendingIterator().hasNext() ? eventSource() : null;
            case SAFE_DODGE_POSITION -> null;
        };
    }
    @Nullable private LivingEntity eventSource() {
        var iterator = events.descendingIterator();
        while (iterator.hasNext()) { var e = iterator.next(); if (e.related() != null && caster.level() instanceof ServerLevel level
                && level.getEntity(e.related()) instanceof LivingEntity living && live(living) != null) return living; }
        return null;
    }
    @Nullable private LivingEntity live(@Nullable LivingEntity e) {
        return e != null && e.isAlive() && TargetSelector.canLock(caster, e) ? e : null;
    }
    private void face(@Nullable Vec3 point) {
        if (point == null) return;
        Vec3 direction = point.subtract(caster.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance()));
        caster.setYRot(yaw); caster.setYHeadRot(yaw); caster.setXRot(pitch);
        if (caster instanceof Mob mob) mob.getLookControl().setLookAt(point.x, point.y, point.z);
    }
    private long now() { return caster.level().getGameTime(); }
}
