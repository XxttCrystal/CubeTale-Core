package com.xxttcrystal.cube_tale_magic_lib.effect;

import com.mojang.serialization.MapCodec;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.SmokeSheetOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Generic library particles; content mods provide effect parameters and emission patterns. */
public final class EffectParticles {
    private static final DeferredRegister<ParticleType<?>> TYPES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, CubeTaleMagicLib.MOD_ID);
    public static final DeferredHolder<ParticleType<?>, ParticleType<SmokeSheetOptions>> SMOKE_SHEET =
            TYPES.register("smoke_sheet", () -> new ParticleType<SmokeSheetOptions>(false) {
                @Override public MapCodec<SmokeSheetOptions> codec() { return SmokeSheetOptions.CODEC; }
                @Override public StreamCodec<? super RegistryFriendlyByteBuf, SmokeSheetOptions> streamCodec() {
                    return SmokeSheetOptions.STREAM_CODEC;
                }
            });

    private EffectParticles() {}
    public static void register(IEventBus bus) { TYPES.register(bus); }
}
