package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import com.mojang.serialization.Codec;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRelations;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.event.SpellEvent;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.*;
import java.util.Objects;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.registries.*;

/** Public configuration, lifecycle and explicit Brain/non-Mob adapter entry points. Server thread only. */
public final class SpellAi {
    private static final DeferredRegister<AttachmentType<?>> REGISTER = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, CubeTaleMagicLib.MOD_ID);
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<String>> PROFILE_OVERRIDE = REGISTER.register("spell_ai_profile",
            () -> AttachmentType.builder(() -> "").serialize(Codec.STRING).build());
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Runtime>> RUNTIME = REGISTER.register("spell_ai_runtime",
            () -> AttachmentType.builder(Runtime::new).build());
    private static final class Runtime {
        long revision = -1;
        String override = "";
        @Nullable SpellAiController controller;
        @Nullable SpellCastingGoal goal;
        boolean external;
        @Nullable SpellAiMovementController.Factory movement;
    }
    private SpellAi() {}

    public static void register(IEventBus bus) {
        REGISTER.register(bus); SpellAiTypes.register(bus); SpellAiProfiles.register(bus);
        SpellAiActions.register(bus); MobAmmo.register(bus);
        NeoForge.EVENT_BUS.addListener(SpellAi::tick);
        NeoForge.EVENT_BUS.addListener(SpellAi::leave);
        NeoForge.EVENT_BUS.addListener(SpellAi::hurt);
        NeoForge.EVENT_BUS.addListener((SpellEvent.Started e) -> signal(e.context().caster(), SpellAiTypes.CAST_STARTED.get(), Unit.INSTANCE, null));
        NeoForge.EVENT_BUS.addListener((SpellEvent.Resolved e) -> signal(e.context().caster(), SpellAiTypes.CAST_RESOLVED.get(), Unit.INSTANCE, null));
        NeoForge.EVENT_BUS.addListener((SpellEvent.End e) -> signal(e.context().caster(), SpellAiTypes.CAST_ENDED.get(), Unit.INSTANCE, null));
    }

    /** Persistent explicit choice; null restores data-pack/Java binding resolution. Invalid IDs disable AI. */
    public static void setProfile(LivingEntity entity, @Nullable ResourceLocation profile) {
        if (entity.level().isClientSide) return;
        entity.setData(PROFILE_OVERRIDE, profile == null ? "" : profile.toString());
        refresh(entity);
    }
    public static Optional<ResourceLocation> profileOverride(LivingEntity entity) {
        String value = entity.getExistingDataOrNull(PROFILE_OVERRIDE);
        return value == null || value.isEmpty() ? Optional.empty() : Optional.ofNullable(ResourceLocation.tryParse(value));
    }
    public static Optional<SpellAiController> controller(LivingEntity entity) {
        if (entity.level().isClientSide) return Optional.empty();
        Runtime runtime = refresh(entity);
        return runtime == null ? Optional.empty() : Optional.ofNullable(runtime.controller);
    }

    /** Opt out of automatic Goal installation before a Brain behavior starts owning navigation. */
    public static void useExternalAdapter(LivingEntity entity, boolean external) {
        if (entity.level().isClientSide) return;
        Runtime runtime = entity.getData(RUNTIME);
        if (runtime.external == external) return;
        detach(entity, runtime); runtime.external = external; runtime.revision = -1;
        refresh(entity);
    }
    public static void setMovementFactory(LivingEntity entity, @Nullable SpellAiMovementController.Factory factory) {
        if (entity.level().isClientSide) return;
        Runtime runtime = entity.getData(RUNTIME);
        detach(entity, runtime);
        runtime.movement = factory;
        runtime.revision = -1;
        refresh(entity);
    }
    public static void tickExternal(LivingEntity entity) {
        useExternalAdapter(entity, true);
        controller(entity).ifPresent(SpellAiController::tick);
    }
    public static void stop(LivingEntity entity) {
        Runtime runtime = entity.getExistingDataOrNull(RUNTIME);
        if (runtime != null && runtime.controller != null) runtime.controller.stop();
    }
    public static <T> void signal(LivingEntity entity, SpellAiEventType<T> type, T payload, @Nullable java.util.UUID related) {
        Runtime runtime = entity.getExistingDataOrNull(RUNTIME);
        if (runtime != null && runtime.controller != null) runtime.controller.signal(type, payload, related);
    }

    @Nullable private static Runtime refresh(LivingEntity entity) {
        String override = entity.getExistingDataOrNull(PROFILE_OVERRIDE);
        if (override == null) override = "";
        Runtime runtime = entity.getExistingDataOrNull(RUNTIME);
        if (runtime != null && runtime.revision == SpellAiProfiles.revision() && Objects.equals(runtime.override, override)) return runtime;
        Optional<SpellAiProfiles.Resolved> resolved;
        if (!override.isEmpty()) {
            var id = ResourceLocation.tryParse(override);
            resolved = id == null ? Optional.empty() : SpellAiProfiles.get(id).map(p -> new SpellAiProfiles.Resolved(id, p));
        } else resolved = SpellAiProfiles.resolve(entity);
        if (runtime == null && resolved.isEmpty()) return null;
        if (runtime == null) runtime = entity.getData(RUNTIME);
        detach(entity, runtime);
        runtime.override = override; runtime.revision = SpellAiProfiles.revision();
        if (resolved.isEmpty()) Mana.setEnabled(entity, false);
        if (resolved.isPresent() && entity.isAlive()) {
            var chosen = resolved.get();
            runtime.controller = new SpellAiController(entity, chosen.id(), chosen.profile(), runtime.movement);
            Mana.setEnabled(entity, chosen.profile().resourceMode() == SpellAiProfile.ResourceMode.MANA);
            // Active Brain activities own navigation. They must explicitly call tickExternal instead.
            if (!runtime.external && entity instanceof Mob mob && mob.getBrain().getActiveActivities().isEmpty()) {
                runtime.goal = new SpellCastingGoal(runtime.controller);
                mob.goalSelector.addGoal(chosen.profile().combat().map(SpellAiProfile.Combat::goalPriority).orElse(1), runtime.goal);
            }
        }
        return runtime;
    }
    private static void detach(LivingEntity entity, Runtime runtime) {
        if (runtime.controller != null) runtime.controller.stop();
        if (runtime.goal != null && entity instanceof Mob mob) mob.goalSelector.removeGoal(runtime.goal);
        runtime.controller = null; runtime.goal = null;
    }
    private static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity entity) || entity.level().isClientSide) return;
        if (!entity.isAlive()) { stop(entity); return; }
        Runtime runtime = refresh(entity);
        if (runtime != null && runtime.controller != null) runtime.controller.observe();
    }
    private static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof LivingEntity entity && !entity.level().isClientSide) {
            Runtime runtime = entity.getExistingDataOrNull(RUNTIME);
            if (runtime != null) { detach(entity, runtime); runtime.revision = -1; }
        }
    }
    private static void hurt(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || event.getNewDamage() <= 0) return;
        var source = event.getSource().getEntity();
        signal(victim, SpellAiTypes.HURT.get(), Unit.INSTANCE, source == null ? null : source.getUUID());
        for (LivingEntity nearby : victim.level().getEntitiesOfClass(LivingEntity.class, victim.getBoundingBox().inflate(32), e -> e != victim)) {
            Runtime runtime = nearby.getExistingDataOrNull(RUNTIME);
            if (runtime != null && runtime.controller != null && nearby.distanceTo(victim) <= runtime.controller.profile().perceptionRange()
                    && SpellRelations.isAlly(nearby, victim)) signal(nearby, SpellAiTypes.ALLY_HURT.get(), Unit.INSTANCE, victim.getUUID());
        }
    }
}
