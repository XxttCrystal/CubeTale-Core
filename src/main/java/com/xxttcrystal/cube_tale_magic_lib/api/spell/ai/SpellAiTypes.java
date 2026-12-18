package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Static extension registries, analogous to advancement condition/trigger registration. */
public final class SpellAiTypes {
    public static final ResourceKey<Registry<SpellAiConditionType<?>>> CONDITION_REGISTRY_KEY = ResourceKey.createRegistryKey(id("spell_ai_condition_type"));
    public static final ResourceKey<Registry<SpellAiEventType<?>>> EVENT_REGISTRY_KEY = ResourceKey.createRegistryKey(id("spell_ai_event_type"));
    public static final DeferredRegister<SpellAiConditionType<?>> CONDITIONS = DeferredRegister.create(CONDITION_REGISTRY_KEY, CubeTaleMagicLib.MOD_ID);
    public static final DeferredRegister<SpellAiEventType<?>> EVENTS = DeferredRegister.create(EVENT_REGISTRY_KEY, CubeTaleMagicLib.MOD_ID);
    public static final Registry<SpellAiConditionType<?>> CONDITION_REGISTRY = CONDITIONS.makeRegistry(builder -> {});
    public static final Registry<SpellAiEventType<?>> EVENT_REGISTRY = EVENTS.makeRegistry(builder -> {});

    public static final DeferredHolder<SpellAiConditionType<?>, SpellAiConditionType<SpellAiConditions.Always>> ALWAYS = condition("always", SpellAiConditions.Always.CODEC);
    public static final DeferredHolder<SpellAiConditionType<?>, SpellAiConditionType<SpellAiConditions.All>> ALL = condition("all", SpellAiConditions.All.CODEC);
    public static final DeferredHolder<SpellAiConditionType<?>, SpellAiConditionType<SpellAiConditions.Any>> ANY = condition("any", SpellAiConditions.Any.CODEC);
    public static final DeferredHolder<SpellAiConditionType<?>, SpellAiConditionType<SpellAiConditions.Not>> NOT = condition("not", SpellAiConditions.Not.CODEC);
    public static final DeferredHolder<SpellAiConditionType<?>, SpellAiConditionType<SpellAiConditions.Health>> HEALTH = condition("health", SpellAiConditions.Health.CODEC);
    public static final DeferredHolder<SpellAiConditionType<?>, SpellAiConditionType<SpellAiConditions.ManaAmount>> MANA = condition("mana", SpellAiConditions.ManaAmount.CODEC);
    public static final DeferredHolder<SpellAiConditionType<?>, SpellAiConditionType<SpellAiConditions.Distance>> DISTANCE = condition("distance", SpellAiConditions.Distance.CODEC);
    public static final DeferredHolder<SpellAiConditionType<?>, SpellAiConditionType<SpellAiConditions.LineOfSight>> LINE_OF_SIGHT = condition("line_of_sight", SpellAiConditions.LineOfSight.CODEC);
    public static final DeferredHolder<SpellAiConditionType<?>, SpellAiConditionType<SpellAiConditions.Effect>> EFFECT = condition("effect", SpellAiConditions.Effect.CODEC);
    public static final DeferredHolder<SpellAiConditionType<?>, SpellAiConditionType<SpellAiConditions.EntityType>> ENTITY_TYPE = condition("entity_type", SpellAiConditions.EntityType.CODEC);
    public static final DeferredHolder<SpellAiConditionType<?>, SpellAiConditionType<SpellAiConditions.Ally>> ALLY = condition("ally", SpellAiConditions.Ally.CODEC);
    public static final DeferredHolder<SpellAiConditionType<?>, SpellAiConditionType<SpellAiConditions.RecentEvent>> RECENT_EVENT = condition("recent_event", SpellAiConditions.RecentEvent.CODEC);

    public static final DeferredHolder<SpellAiEventType<?>, SpellAiEventType<Unit>> HURT = event("hurt");
    public static final DeferredHolder<SpellAiEventType<?>, SpellAiEventType<Unit>> PROJECTILE_THREAT = event("projectile_threat");
    public static final DeferredHolder<SpellAiEventType<?>, SpellAiEventType<Unit>> ALLY_HURT = event("ally_hurt");
    public static final DeferredHolder<SpellAiEventType<?>, SpellAiEventType<Unit>> TARGET_ACQUIRED = event("target_acquired");
    public static final DeferredHolder<SpellAiEventType<?>, SpellAiEventType<Unit>> TARGET_LOST = event("target_lost");
    public static final DeferredHolder<SpellAiEventType<?>, SpellAiEventType<Unit>> CAST_STARTED = event("cast_started");
    public static final DeferredHolder<SpellAiEventType<?>, SpellAiEventType<Unit>> CAST_RESOLVED = event("cast_resolved");
    public static final DeferredHolder<SpellAiEventType<?>, SpellAiEventType<Unit>> CAST_ENDED = event("cast_ended");

    private SpellAiTypes() {}

    private static <T extends SpellAiCondition> DeferredHolder<SpellAiConditionType<?>, SpellAiConditionType<T>> condition(String path, MapCodec<T> codec) {
        return CONDITIONS.register(path, () -> new SpellAiConditionType<>(codec));
    }

    private static DeferredHolder<SpellAiEventType<?>, SpellAiEventType<Unit>> event(String path) {
        return EVENTS.register(path, () -> new SpellAiEventType<>(Codec.unit(Unit.INSTANCE)));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Codec<SpellAiCondition> conditionCodec() {
        return CONDITION_REGISTRY.byNameCodec().dispatch("type", SpellAiCondition::type,
                type -> (MapCodec) type.codec());
    }

    public static void register(IEventBus modBus) { CONDITIONS.register(modBus); EVENTS.register(modBus); }
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path); }
}
