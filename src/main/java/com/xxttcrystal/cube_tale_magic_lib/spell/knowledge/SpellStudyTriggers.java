package com.xxttcrystal.cube_tale_magic_lib.spell.knowledge;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import java.util.List;
import java.util.Optional;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.ConsumeItemTrigger;
import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootContext;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.StatAwardEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Advancement triggers for study requirements:
 * <ul>
 *   <li>{@code cube_tale_magic_lib:cast_spell} — conditions {@code spell} (optional, any spell when absent),
 *   {@code source} (optional, lower-case {@link CastSource}) and {@code count} (cumulative casts, default 1).</li>
 *   <li>{@code cube_tale_magic_lib:learn_spell} — condition {@code spell} (optional).</li>
 *   <li>{@code cube_tale_magic_lib:melee_kill} — the player's own melee hit killed an entity (projectiles and spells
 *   do not count). Conditions {@code entity} (optional entity predicate on the victim), {@code empty_hand}
 *   (optional, main hand empty at the kill) and {@code enemy} (optional, victim is a vanilla {@code Enemy}).</li>
 *   <li>{@code cube_tale_magic_lib:player_death} — an actual player death, after totem protection. Condition
 *   {@code damage_type} (optional) matches an exact damage-type registry ID.</li>
 *   <li>{@code cube_tale_magic_lib:consume_food} — finished consuming food (including a placed cake slice).
 *   Reuses vanilla consume-item conditions, including the optional {@code item} predicate; cake uses its item.</li>
 *   <li>{@code cube_tale_magic_lib:damage_totem_survival} — survived one damage call by successfully using a totem.
 *   Optional {@code damage_types} limits exact source types; {@code damage_over} is an exclusive lower bound on
 *   the final health damage after armor, effects and absorption, including lethal overflow.</li>
 * </ul>
 */
public final class SpellStudyTriggers {
    private static final DeferredRegister<CriterionTrigger<?>> REGISTER =
            DeferredRegister.create(Registries.TRIGGER_TYPE, CubeTaleMagicLib.MOD_ID);
    public static final DeferredHolder<CriterionTrigger<?>, CastSpellTrigger> CAST_SPELL =
            REGISTER.register("cast_spell", CastSpellTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, LearnSpellTrigger> LEARN_SPELL =
            REGISTER.register("learn_spell", LearnSpellTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, MeleeKillTrigger> MELEE_KILL =
            REGISTER.register("melee_kill", MeleeKillTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, PlayerDeathTrigger> PLAYER_DEATH =
            REGISTER.register("player_death", PlayerDeathTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, ConsumeItemTrigger> CONSUME_FOOD =
            REGISTER.register("consume_food", ConsumeItemTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, DamageTotemSurvivalTrigger> DAMAGE_TOTEM_SURVIVAL =
            REGISTER.register("damage_totem_survival", DamageTotemSurvivalTrigger::new);

    private SpellStudyTriggers() {}

    public static void register(IEventBus modBus) {
        REGISTER.register(modBus);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, SpellStudyTriggers::died);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SpellStudyTriggers::consumed);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SpellStudyTriggers::cakeEaten);
    }

    private static void consumed(LivingEntityUseItemEvent.Finish event) {
        // Finish keeps the original stack, including the last food item and food with a bowl/bottle remainder.
        if (event.getEntity() instanceof ServerPlayer player && event.getItem().getFoodProperties(player) != null)
            CONSUME_FOOD.get().trigger(player, event.getItem());
    }

    private static void cakeEaten(StatAwardEvent event) {
        // Placed cake bypasses item-use completion, but awards this stat for each successfully eaten slice.
        if (event.getEntity() instanceof ServerPlayer player
                && event.getStat().equals(Stats.CUSTOM.get(Stats.EAT_CAKE_SLICE))
                && event.getValue() > player.getStats().getValue(event.getStat()))
            CONSUME_FOOD.get().trigger(player, new ItemStack(Items.CAKE));
    }

    /** A kill counts as melee when the player is both the attacker and the direct source (no arrow, no spell). */
    private static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity().level().isClientSide) return;
        var source = event.getSource();
        // LivingDeathEvent is raised by die(), after vanilla totem protection has failed.
        if (event.getEntity() instanceof ServerPlayer player) PLAYER_DEATH.get().trigger(player, source);
        if (source.getEntity() instanceof ServerPlayer player && source.getDirectEntity() == player
                && source.is(DamageTypes.PLAYER_ATTACK))
            MELEE_KILL.get().trigger(player, event.getEntity());
    }

    public static final class PlayerDeathTrigger extends SimpleCriterionTrigger<PlayerDeathTrigger.Instance> {
        @Override
        public Codec<Instance> codec() { return Instance.CODEC; }

        public void trigger(ServerPlayer player, DamageSource source) {
            trigger(player, instance -> instance.damageType().map(id ->
                    source.is(ResourceKey.create(Registries.DAMAGE_TYPE, id))).orElse(true));
        }

        public record Instance(Optional<ContextAwarePredicate> player, Optional<ResourceLocation> damageType)
                implements SimpleInstance {
            public static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
                    EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player),
                    ResourceLocation.CODEC.optionalFieldOf("damage_type").forGetter(Instance::damageType)
            ).apply(i, Instance::new));
        }
    }

    /** A successful totem use and the final damage must belong to the same completed hurt call. */
    public static final class DamageTotemSurvivalTrigger extends SimpleCriterionTrigger<DamageTotemSurvivalTrigger.Instance> {
        @Override
        public Codec<Instance> codec() { return Instance.CODEC; }

        public void trigger(ServerPlayer player, DamageSource source, float finalDamage) {
            if (!player.isAlive() || !Float.isFinite(finalDamage)) return;
            trigger(player, instance -> instance.matches(source, finalDamage));
        }

        public record Instance(Optional<ContextAwarePredicate> player, List<ResourceLocation> damageTypes,
                               double damageOver) implements SimpleInstance {
            public static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
                    EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player),
                    ResourceLocation.CODEC.listOf().optionalFieldOf("damage_types", List.of()).forGetter(Instance::damageTypes),
                    Codec.doubleRange(0, Double.MAX_VALUE).optionalFieldOf("damage_over", 0.0).forGetter(Instance::damageOver)
            ).apply(i, Instance::new));

            public Instance { damageTypes = List.copyOf(damageTypes); }

            boolean matches(DamageSource source, float finalDamage) {
                return finalDamage > damageOver && (damageTypes.isEmpty() || damageTypes.stream().anyMatch(id ->
                        source.is(ResourceKey.create(Registries.DAMAGE_TYPE, id))));
            }
        }
    }

    private static final Codec<CastSource> SOURCE_CODEC = StringRepresentable.fromEnum(SourceName::values)
            .xmap(SourceName::source, SourceName::of);

    /** String names of cast sources for JSON. */
    private enum SourceName implements StringRepresentable {
        PLAYER, MOB, COMMAND, API, CORE, ENCHANTED_CORE, FORM;

        CastSource source() { return CastSource.valueOf(name()); }

        static SourceName of(CastSource source) { return valueOf(source.name()); }

        @Override
        public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public static final class CastSpellTrigger extends SimpleCriterionTrigger<CastSpellTrigger.Instance> {
        @Override
        public Codec<Instance> codec() { return Instance.CODEC; }

        /** Called after a cast completed, with the per-spell and total counts after counting it. */
        public void trigger(ServerPlayer player, ResourceLocation spell, CastSource source, int spellCount, int totalCount) {
            trigger(player, instance -> instance.matches(spell, source, spellCount, totalCount));
        }

        public record Instance(Optional<ContextAwarePredicate> player, Optional<ResourceLocation> spell,
                               Optional<CastSource> source, int count) implements SimpleInstance {
            public static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
                    EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player),
                    ResourceLocation.CODEC.optionalFieldOf("spell").forGetter(Instance::spell),
                    SOURCE_CODEC.optionalFieldOf("source").forGetter(Instance::source),
                    Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("count", 1).forGetter(Instance::count)
            ).apply(i, Instance::new));

            boolean matches(ResourceLocation id, CastSource castSource, int spellCount, int totalCount) {
                if (spell.isPresent() && !spell.get().equals(id)) return false;
                if (source.isPresent() && source.get() != castSource) return false;
                return (spell.isPresent() ? spellCount : totalCount) >= count;
            }
        }
    }

    public static final class LearnSpellTrigger extends SimpleCriterionTrigger<LearnSpellTrigger.Instance> {
        @Override
        public Codec<Instance> codec() { return Instance.CODEC; }

        public void trigger(ServerPlayer player, ResourceLocation spell) {
            trigger(player, instance -> instance.spell().map(spell::equals).orElse(true));
        }

        public record Instance(Optional<ContextAwarePredicate> player, Optional<ResourceLocation> spell)
                implements SimpleInstance {
            public static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
                    EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player),
                    ResourceLocation.CODEC.optionalFieldOf("spell").forGetter(Instance::spell)
            ).apply(i, Instance::new));
        }
    }

    public static final class MeleeKillTrigger extends SimpleCriterionTrigger<MeleeKillTrigger.Instance> {
        @Override
        public Codec<Instance> codec() { return Instance.CODEC; }

        public void trigger(ServerPlayer player, LivingEntity victim) {
            LootContext context = EntityPredicate.createContext(player, victim);
            boolean emptyHand = player.getMainHandItem().isEmpty();
            boolean enemy = victim instanceof Enemy;
            trigger(player, instance -> instance.matches(context, emptyHand, enemy));
        }

        public record Instance(Optional<ContextAwarePredicate> player, Optional<ContextAwarePredicate> entity,
                               Optional<Boolean> emptyHand, Optional<Boolean> enemy) implements SimpleInstance {
            public static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
                    EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player),
                    EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("entity").forGetter(Instance::entity),
                    Codec.BOOL.optionalFieldOf("empty_hand").forGetter(Instance::emptyHand),
                    Codec.BOOL.optionalFieldOf("enemy").forGetter(Instance::enemy)
            ).apply(i, Instance::new));

            boolean matches(LootContext victim, boolean isEmptyHand, boolean isEnemy) {
                if (emptyHand.isPresent() && emptyHand.get() != isEmptyHand) return false;
                if (enemy.isPresent() && enemy.get() != isEnemy) return false;
                return entity.isEmpty() || entity.get().matches(victim);
            }
        }
    }
}
