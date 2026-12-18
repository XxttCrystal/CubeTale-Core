package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.SpellAiProfile;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;

/** Built-in predicates; custom types use the same public dispatch codec. Bounds are inclusive. */
public final class SpellAiConditions {
    private SpellAiConditions() {}
    public enum Subject { SELF, TARGET;
        @Nullable public LivingEntity entity(SpellAiContext c) { return this == SELF ? c.caster() : c.target(); }
    }
    private static final Codec<Subject> SUBJECT = SpellAiProfile.names(Subject.class);
    private static final double LIMIT = Double.MAX_VALUE;

    public record Always(boolean value) implements SpellAiCondition {
        public static final MapCodec<Always> CODEC = Codec.BOOL.optionalFieldOf("value", true).xmap(Always::new, Always::value);
        public SpellAiConditionType<?> type() { return SpellAiTypes.ALWAYS.get(); }
        public boolean test(SpellAiContext c) { return value; }
    }
    public record All(List<SpellAiCondition> conditions) implements SpellAiCondition {
        public static final MapCodec<All> CODEC = SpellAiCondition.CODEC.listOf().fieldOf("conditions").xmap(All::new, All::conditions);
        public All { conditions = List.copyOf(conditions); }
        public SpellAiConditionType<?> type() { return SpellAiTypes.ALL.get(); }
        public boolean test(SpellAiContext c) { return conditions.stream().allMatch(condition -> condition.test(c)); }
    }
    public record Any(List<SpellAiCondition> conditions) implements SpellAiCondition {
        public static final MapCodec<Any> CODEC = SpellAiCondition.CODEC.listOf().fieldOf("conditions").xmap(Any::new, Any::conditions);
        public Any { conditions = List.copyOf(conditions); }
        public SpellAiConditionType<?> type() { return SpellAiTypes.ANY.get(); }
        public boolean test(SpellAiContext c) { return conditions.stream().anyMatch(condition -> condition.test(c)); }
    }
    public record Not(SpellAiCondition condition) implements SpellAiCondition {
        public static final MapCodec<Not> CODEC = SpellAiCondition.CODEC.fieldOf("condition").xmap(Not::new, Not::condition);
        public SpellAiConditionType<?> type() { return SpellAiTypes.NOT.get(); }
        public boolean test(SpellAiContext c) { return !condition.test(c); }
    }
    public record Health(Subject subject, double min, double max, boolean fraction) implements SpellAiCondition {
        public static final MapCodec<Health> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                SUBJECT.optionalFieldOf("subject", Subject.SELF).forGetter(Health::subject),
                Codec.DOUBLE.optionalFieldOf("min", -LIMIT).forGetter(Health::min),
                Codec.DOUBLE.optionalFieldOf("max", LIMIT).forGetter(Health::max),
                Codec.BOOL.optionalFieldOf("fraction", true).forGetter(Health::fraction)
        ).apply(i, Health::new));
        public Health { bounds(min, max); }
        public SpellAiConditionType<?> type() { return SpellAiTypes.HEALTH.get(); }
        public boolean test(SpellAiContext c) {
            LivingEntity entity = subject.entity(c);
            if (entity == null) return false;
            double value = Vitality.getLogicalHealth(entity);
            if (fraction) value = entity.getMaxHealth() <= 0 ? 0 : value / entity.getMaxHealth();
            return value >= min && value <= max;
        }
    }
    public record ManaAmount(Subject subject, double min, double max, boolean fraction) implements SpellAiCondition {
        public static final MapCodec<ManaAmount> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                SUBJECT.optionalFieldOf("subject", Subject.SELF).forGetter(ManaAmount::subject),
                Codec.DOUBLE.optionalFieldOf("min", 0.0).forGetter(ManaAmount::min),
                Codec.DOUBLE.optionalFieldOf("max", LIMIT).forGetter(ManaAmount::max),
                Codec.BOOL.optionalFieldOf("fraction", true).forGetter(ManaAmount::fraction)
        ).apply(i, ManaAmount::new));
        public ManaAmount { bounds(min, max); }
        public SpellAiConditionType<?> type() { return SpellAiTypes.MANA.get(); }
        public boolean test(SpellAiContext c) {
            LivingEntity entity = subject.entity(c);
            if (entity == null) return false;
            double capacity = Math.max(0, ModAttributes.value(entity, "max_mana"));
            Double stored = entity.getExistingDataOrNull(Mana.CURRENT);
            double value = stored == null || stored < 0 || !Double.isFinite(stored) ? capacity : Math.min(stored, capacity);
            if (fraction) value = capacity <= 0 ? 0 : value / capacity;
            return value >= min && value <= max;
        }
    }
    public record Distance(double min, double max) implements SpellAiCondition {
        public static final MapCodec<Distance> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.doubleRange(0, 256).optionalFieldOf("min", 0.0).forGetter(Distance::min),
                Codec.doubleRange(0, 256).optionalFieldOf("max", 16.0).forGetter(Distance::max)
        ).apply(i, Distance::new));
        public Distance { bounds(min, max); if (min < 0 || max > 256) throw new IllegalArgumentException("invalid distance"); }
        public SpellAiConditionType<?> type() { return SpellAiTypes.DISTANCE.get(); }
        public boolean test(SpellAiContext c) {
            if (c.target() == null) return false;
            double value = c.caster().distanceToSqr(c.target());
            return value >= min * min && value <= max * max;
        }
    }
    public record LineOfSight(boolean visible) implements SpellAiCondition {
        public static final MapCodec<LineOfSight> CODEC = Codec.BOOL.optionalFieldOf("visible", true).xmap(LineOfSight::new, LineOfSight::visible);
        public SpellAiConditionType<?> type() { return SpellAiTypes.LINE_OF_SIGHT.get(); }
        public boolean test(SpellAiContext c) { return c.target() != null && c.caster().hasLineOfSight(c.target()) == visible; }
    }
    public record Effect(Subject subject, ResourceLocation effect, boolean present) implements SpellAiCondition {
        public static final MapCodec<Effect> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                SUBJECT.optionalFieldOf("subject", Subject.SELF).forGetter(Effect::subject),
                ResourceLocation.CODEC.fieldOf("effect").forGetter(Effect::effect),
                Codec.BOOL.optionalFieldOf("present", true).forGetter(Effect::present)
        ).apply(i, Effect::new));
        public SpellAiConditionType<?> type() { return SpellAiTypes.EFFECT.get(); }
        public boolean test(SpellAiContext c) {
            LivingEntity entity = subject.entity(c);
            var holder = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceKey.create(Registries.MOB_EFFECT, effect));
            return entity != null && holder.isPresent() && entity.hasEffect(holder.get()) == present;
        }
    }
    public record EntityType(Subject subject, Optional<ResourceLocation> entityType, Optional<ResourceLocation> entityTag) implements SpellAiCondition {
        public static final MapCodec<EntityType> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                SUBJECT.optionalFieldOf("subject", Subject.TARGET).forGetter(EntityType::subject),
                ResourceLocation.CODEC.optionalFieldOf("entity_type").forGetter(EntityType::entityType),
                ResourceLocation.CODEC.optionalFieldOf("entity_tag").forGetter(EntityType::entityTag)
        ).apply(i, EntityType::new));
        public EntityType { if (entityType.isPresent() == entityTag.isPresent()) throw new IllegalArgumentException("exactly one entity_type or entity_tag required"); }
        public SpellAiConditionType<?> type() { return SpellAiTypes.ENTITY_TYPE.get(); }
        public boolean test(SpellAiContext c) {
            LivingEntity entity = subject.entity(c);
            if (entity == null) return false;
            return entityType.map(id -> BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).equals(id))
                    .orElseGet(() -> entity.getType().is(TagKey.create(Registries.ENTITY_TYPE, entityTag.orElseThrow())));
        }
    }
    public record Ally(boolean allied) implements SpellAiCondition {
        public static final MapCodec<Ally> CODEC = Codec.BOOL.optionalFieldOf("allied", true).xmap(Ally::new, Ally::allied);
        public SpellAiConditionType<?> type() { return SpellAiTypes.ALLY.get(); }
        public boolean test(SpellAiContext c) { return c.target() != null && c.allies().test(c.caster(), c.target()) == allied; }
    }
    public record RecentEvent(ResourceLocation event, int withinTicks, Optional<Subject> related) implements SpellAiCondition {
        private static final Codec<ResourceLocation> EVENT = ResourceLocation.CODEC.validate(id -> SpellAiTypes.EVENT_REGISTRY.containsKey(id)
                ? DataResult.success(id) : DataResult.error(() -> "unknown spell AI event " + id));
        public static final MapCodec<RecentEvent> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                EVENT.fieldOf("event").forGetter(RecentEvent::event),
                Codec.intRange(0, 12000).optionalFieldOf("within_ticks", 40).forGetter(RecentEvent::withinTicks),
                SUBJECT.optionalFieldOf("related").forGetter(RecentEvent::related)
        ).apply(i, RecentEvent::new));
        public RecentEvent { if (withinTicks < 0 || withinTicks > 12000) throw new IllegalArgumentException("invalid recent event duration"); }
        public SpellAiConditionType<?> type() { return SpellAiTypes.RECENT_EVENT.get(); }
        public boolean test(SpellAiContext c) {
            LivingEntity entity = related.map(subject -> subject.entity(c)).orElse(null);
            return (related.isEmpty() || entity != null) && c.events().has(event, withinTicks, entity);
        }
    }
    private static void bounds(double min, double max) {
        if (!Double.isFinite(min) || !Double.isFinite(max) || min > max) throw new IllegalArgumentException("invalid condition bounds");
    }
}
