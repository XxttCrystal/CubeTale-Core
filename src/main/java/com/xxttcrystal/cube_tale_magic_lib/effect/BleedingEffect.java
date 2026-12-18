package com.xxttcrystal.cube_tale_magic_lib.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.OffensiveSnapshot;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageBranch;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageHelper;
import com.xxttcrystal.cube_tale_magic_lib.registry.DamageBranches;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModDamageTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class BleedingEffect extends MobEffect {
    private static final String LEGACY_NAMESPACE = "cube_magic_content";
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, LEGACY_NAMESPACE);
    private static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, LEGACY_NAMESPACE);
    public static final DeferredHolder<MobEffect, BleedingEffect> EFFECT = EFFECTS.register("bleeding", BleedingEffect::new);
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> BLOOD_DROP = PARTICLES.register("blood_drop", () -> new SimpleParticleType(false));
    private static final int PERIOD = 20;
    // Identify only this pulse during nested hurt callbacks, not unrelated true damage.
    private static final ThreadLocal<DamageSource> PULSE = new ThreadLocal<>();
    private static final Codec<OffensiveSnapshot> SNAPSHOT = CompoundTag.CODEC.xmap(OffensiveSnapshot::load, OffensiveSnapshot::save);
    private static final Codec<State> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.intRange(1, PERIOD).fieldOf("ticks").forGetter(State::ticks),
            SNAPSHOT.optionalFieldOf("attacker").forGetter(State::attacker)
    ).apply(instance, State::new));
    private static final State EMPTY = new State(PERIOD, Optional.empty());
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(
            NeoForgeRegistries.Keys.ATTACHMENT_TYPES, LEGACY_NAMESPACE);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<State>> STATE = ATTACHMENTS.register("bleeding", () ->
            AttachmentType.builder(() -> EMPTY).serialize(CODEC).build());

    public BleedingEffect() { super(MobEffectCategory.HARMFUL, 0xA52646); }

    @Override public net.minecraft.core.particles.ParticleOptions createParticleOptions(MobEffectInstance effect) {
        return BLOOD_DROP.get();
    }

    public static void register(IEventBus bus) {
        EFFECTS.register(bus);
        PARTICLES.register(bus);
        ATTACHMENTS.register(bus);
        NeoForge.EVENT_BUS.addListener(BleedingEffect::removed);
        NeoForge.EVENT_BUS.addListener(BleedingEffect::expired);
    }

    public static void apply(LivingEntity target, LivingEntity source, OffensiveSnapshot snapshot, int ticks) {
        if (!(target.level() instanceof ServerLevel) || !target.isAlive()) return;
        var previous = target.getEffect(EFFECT);
        if (previous != null && previous.getAmplifier() > 0) return;
        int untilPulse = previous == null ? PERIOD : target.getData(STATE).ticks();
        if (target.addEffect(new MobEffectInstance(EFFECT, ticks), source)) {
            target.setData(STATE, new State(untilPulse, Optional.of(snapshot)));
        }
    }

    @Deprecated
    public static void apply(LivingEntity target, LivingEntity source, OffensiveSnapshot snapshot, int ticks, ResourceKey<DamageBranch> ignored) {
        apply(target, source, snapshot, ticks);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) { return true; }

    @Override
    public boolean applyEffectTick(LivingEntity target, int amplifier) {
        if (!(target.level() instanceof ServerLevel level)) return true;
        State state = target.getData(STATE);
        if (state.ticks() > 1) {
            target.setData(STATE, new State(state.ticks() - 1, state.attacker()));
            return true;
        }
        target.setData(STATE, new State(PERIOD, state.attacker()));
        OffensiveSnapshot snapshot = state.attacker().orElseGet(() -> OffensiveSnapshot.capture(null));
        Entity owner = snapshot.owner() == null ? null : level.getServer().getPlayerList().getPlayer(snapshot.owner());
        if (owner == null && snapshot.owner() != null) owner = level.getEntity(snapshot.owner());
        level.sendParticles(BLOOD_DROP.get(),
                target.getX(), target.getY(0.55), target.getZ(), 7, target.getBbWidth() * 0.3, 0.18, target.getBbWidth() * 0.3, 0.06);
        DamageSource source = DamageHelper.source(level, ModDamageTypes.TRUE, DamageBranches.TRUE.getKey(),
                null, owner, null, snapshot);
        DamageSource previous = PULSE.get();
        PULSE.set(source);
        try {
            target.hurt(source, amplifier + 1.0F);
        } finally {
            if (previous == null) PULSE.remove();
            else PULSE.set(previous);
        }
        return true;
    }

    public static boolean isBleedingDamage(DamageSource source) { return source != null && source == PULSE.get(); }

    private static void removed(MobEffectEvent.Remove event) {
        if (event.getEffect().equals(EFFECT)) event.getEntity().removeData(STATE);
    }

    private static void expired(MobEffectEvent.Expired event) {
        if (event.getEffectInstance() != null && event.getEffectInstance().is(EFFECT)) {
            event.getEntity().removeData(STATE);
        }
    }

    private record State(int ticks, Optional<OffensiveSnapshot> attacker) {}
}
