package com.xxttcrystal.cube_tale_magic_lib.spell.ai;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.MobAmmo;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiAction;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiCondition;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiConditions;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/** Immutable reusable caster configuration. A binding chooses at most one profile per entity. */
public record SpellAiProfile(ResourceMode resourceMode, int decisionInterval, double perceptionRange,
                             List<Behavior> behaviors, Optional<Combat> combat) {
    public enum CastMovement { AUTO, HOLD, SPELL_CONTROLLED }
    public record Combat(MobAmmo.Mode ammo, double speed, boolean strafe, int goalPriority) {
        public static final Combat DEFAULT = new Combat(MobAmmo.Mode.INFINITE_ARROWS, 1, true, 1);
        public static final Codec<Combat> CODEC = RecordCodecBuilder.create(group -> group.group(
                names(MobAmmo.Mode.class).optionalFieldOf("ammo", DEFAULT.ammo()).forGetter(Combat::ammo),
                Codec.doubleRange(0.01, 4).optionalFieldOf("speed", DEFAULT.speed()).forGetter(Combat::speed),
                Codec.BOOL.optionalFieldOf("strafe", DEFAULT.strafe()).forGetter(Combat::strafe),
                Codec.intRange(0, 100).optionalFieldOf("goal_priority", DEFAULT.goalPriority()).forGetter(Combat::goalPriority)
        ).apply(group, Combat::new));
        public Combat {
            Objects.requireNonNull(ammo);
            if (!Double.isFinite(speed) || speed < 0.01 || speed > 4 || goalPriority < 0 || goalPriority > 100)
                throw new IllegalArgumentException("Invalid combat movement settings");
        }
    }
    public SpellAiProfile(ResourceMode resourceMode, int decisionInterval, double perceptionRange, List<Behavior> behaviors) {
        this(resourceMode, decisionInterval, perceptionRange, behaviors, Optional.empty());
    }
    public enum ResourceMode { MANA, COOLDOWN_ONLY }
    public enum Category { ATTACK, SELF_HEAL, BUFF, ALLY_HEAL, DEFENSE, RAPID_MOVEMENT, DODGE,
        SELF_DEFENSE, ALLY_SUPPORT, MOVEMENT, SUMMON, HEALING, UTILITY }
    public enum TargetSelector { SELF, CURRENT_TARGET, NEAREST_ENEMY, NEAREST_ALLY, OWNER, EVENT_SOURCE,
        LOWEST_HEALTH_ALLY, APPROACH_POSITION, SAFE_DODGE_POSITION }

    public static final Codec<SpellAiProfile> CODEC = RecordCodecBuilder.create(i -> i.group(
            names(ResourceMode.class).optionalFieldOf("resource_mode", ResourceMode.COOLDOWN_ONLY).forGetter(SpellAiProfile::resourceMode),
            Codec.intRange(1, 1200).optionalFieldOf("decision_interval", 5).forGetter(SpellAiProfile::decisionInterval),
            Codec.doubleRange(0, 256).optionalFieldOf("perception_range", 16.0).forGetter(SpellAiProfile::perceptionRange),
            Behavior.CODEC.listOf().fieldOf("behaviors").forGetter(SpellAiProfile::behaviors),
            Combat.CODEC.optionalFieldOf("combat").forGetter(SpellAiProfile::combat)
    ).apply(i, SpellAiProfile::new));

    public SpellAiProfile {
        Objects.requireNonNull(resourceMode);
        Objects.requireNonNull(combat);
        if (combat.isEmpty() && behaviors.stream().anyMatch(behavior -> behavior.action().isPresent()
                && !(behavior.action().get() instanceof com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiActions.Cast)))
            throw new IllegalArgumentException("Non-spell actions require combat settings");
        behaviors = List.copyOf(behaviors);
        if (decisionInterval < 1 || decisionInterval > 1200 || !Double.isFinite(perceptionRange)
                || perceptionRange < 0 || perceptionRange > 256) throw new IllegalArgumentException("invalid profile timing/range");
        var ids = new HashSet<ResourceLocation>();
        for (Behavior behavior : behaviors)
            if (!ids.add(behavior.id())) throw new IllegalArgumentException("duplicate behavior id " + behavior.id());
    }

    public record Behavior(ResourceLocation id, Category category, Optional<ResourceLocation> spell,
                           Optional<ResourceLocation> chain, int level, TargetSelector target,
                           SpellAiCondition condition, int priority, double weight, double releaseCharge,
                           int channelTicks, double minDistance, double maxDistance, boolean interruptible,
                           boolean canInterrupt, Optional<Integer> recastTicks, Optional<SpellAiAction> action,
                           CastMovement castMovement) {
        private record ActionFields(Optional<ResourceLocation> spell, Optional<ResourceLocation> chain, Optional<SpellAiAction> action) {
            static final MapCodec<ActionFields> CODEC = RecordCodecBuilder.mapCodec(group -> group.group(
                    ResourceLocation.CODEC.optionalFieldOf("spell").forGetter(ActionFields::spell),
                    ResourceLocation.CODEC.optionalFieldOf("chain").forGetter(ActionFields::chain),
                    SpellAiAction.CODEC.optionalFieldOf("action").forGetter(ActionFields::action)
            ).apply(group, ActionFields::new));
        }
        public Behavior(ResourceLocation id, Category category, Optional<ResourceLocation> spell, Optional<ResourceLocation> chain,
                        int level, TargetSelector target, SpellAiCondition condition, int priority, double weight, double releaseCharge,
                        int channelTicks, double minDistance, double maxDistance, boolean interruptible, boolean canInterrupt,
                        Optional<Integer> recastTicks) {
            this(id, category, spell, chain, level, target, condition, priority, weight, releaseCharge, channelTicks,
                    minDistance, maxDistance, interruptible, canInterrupt, recastTicks, Optional.empty(), defaultMovement(category));
        }
        private static CastMovement defaultMovement(Category category) {
            return category == Category.RAPID_MOVEMENT || category == Category.DODGE ? CastMovement.SPELL_CONTROLLED : CastMovement.AUTO;
        }
        public Optional<ResourceLocation> spellId() {
            return action.orElse(null) instanceof com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiActions.Spell value ? Optional.of(value.id()) : spell;
        }
        public Optional<ResourceLocation> chainId() {
            return action.orElse(null) instanceof com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiActions.Chain value ? Optional.of(value.id()) : chain;
        }
        public static final Codec<Behavior> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("id").forGetter(Behavior::id),
                names(Category.class).optionalFieldOf("category", Category.ATTACK).forGetter(Behavior::category),
                ActionFields.CODEC.forGetter(value -> new ActionFields(value.spell(), value.chain(), value.action())),
                Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("level", 1).forGetter(Behavior::level),
                names(TargetSelector.class).optionalFieldOf("target", TargetSelector.CURRENT_TARGET).forGetter(Behavior::target),
                SpellAiCondition.CODEC.optionalFieldOf("condition", new SpellAiConditions.Always(true)).forGetter(Behavior::condition),
                Codec.INT.optionalFieldOf("priority", 0).forGetter(Behavior::priority),
                Codec.doubleRange(0, 1000000).optionalFieldOf("weight", 1.0).forGetter(Behavior::weight),
                Codec.doubleRange(0, 1).optionalFieldOf("release_charge", 1.0).forGetter(Behavior::releaseCharge),
                Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("channel_ticks", 40).forGetter(Behavior::channelTicks),
                Codec.doubleRange(0, 256).optionalFieldOf("min_distance", 0.0).forGetter(Behavior::minDistance),
                Codec.doubleRange(0, 256).optionalFieldOf("max_distance", 16.0).forGetter(Behavior::maxDistance),
                Codec.BOOL.optionalFieldOf("interruptible", false).forGetter(Behavior::interruptible),
                Codec.BOOL.optionalFieldOf("can_interrupt", false).forGetter(Behavior::canInterrupt),
                Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("recast_ticks").forGetter(Behavior::recastTicks),
                names(CastMovement.class).optionalFieldOf("cast_movement").forGetter(value -> value.castMovement() == defaultMovement(value.category())
                        ? Optional.empty() : Optional.of(value.castMovement()))
        ).apply(i, (id, category, fields, level, target, condition, priority, weight, releaseCharge, channelTicks,
                    minDistance, maxDistance, interruptible, canInterrupt, recastTicks, movement) -> new Behavior(id, category,
                fields.spell(), fields.chain(), level, target, condition, priority, weight, releaseCharge, channelTicks,
                minDistance, maxDistance, interruptible, canInterrupt, recastTicks, fields.action(), movement.orElse(defaultMovement(category)))));

        public Behavior {
            Objects.requireNonNull(id); Objects.requireNonNull(category); Objects.requireNonNull(target);
            Objects.requireNonNull(condition); Objects.requireNonNull(spell); Objects.requireNonNull(chain);
            Objects.requireNonNull(recastTicks);
            Objects.requireNonNull(action); Objects.requireNonNull(castMovement);
            if ((spell.isPresent() ? 1 : 0) + (chain.isPresent() ? 1 : 0) + (action.isPresent() ? 1 : 0) != 1)
                throw new IllegalArgumentException("exactly one of spell, chain or action required");
            if (level < 1 || !Double.isFinite(weight) || weight < 0 || weight > 1000000
                    || !Double.isFinite(releaseCharge) || releaseCharge < 0 || releaseCharge > 1
                    || channelTicks < 1 || !Double.isFinite(minDistance) || !Double.isFinite(maxDistance)
                    || minDistance < 0 || maxDistance < minDistance || maxDistance > 256
                    || recastTicks.orElse(0) < 0) throw new IllegalArgumentException("invalid behavior limits " + id);
        }
    }

    public static <E extends Enum<E>> Codec<E> names(Class<E> type) {
        return Codec.STRING.comapFlatMap(value -> {
            try { return DataResult.success(Enum.valueOf(type, value.toUpperCase(Locale.ROOT))); }
            catch (IllegalArgumentException e) { return DataResult.error(() -> "unknown " + type.getSimpleName() + ": " + value); }
        }, value -> value.name().toLowerCase(Locale.ROOT));
    }
}
