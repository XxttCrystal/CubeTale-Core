package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.xxttcrystal.cube_tale_magic_lib.effect.EffectParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * A tintable animated, horizontal double-sided smoke sheet. {@code size} is the initial quad half-width in blocks; {@code growth} is the
 * final-to-initial size ratio. Position and exact initial velocity use the standard {@code Level.addParticle}
 * arguments. The particle has no gravity, collision, player attraction or gameplay state.
 */
public record SmokeSheetOptions(int rgb, float alpha, float size, int lifetime, float growth) implements ParticleOptions {
    public static final float MIN_SIZE = 0.015625f, MAX_SIZE = 8, MIN_GROWTH = 0.125f, MAX_GROWTH = 8;
    public static final int MAX_LIFETIME = 1200;
    public static final SmokeSheetOptions DEFAULT = new SmokeSheetOptions(0xFFFFFF, 0.8f, 0.5f, 24, 1.6f);
    public static final MapCodec<SmokeSheetOptions> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.intRange(0, 0xFFFFFF).fieldOf("rgb").forGetter(SmokeSheetOptions::rgb),
            Codec.floatRange(0, 1).fieldOf("alpha").forGetter(SmokeSheetOptions::alpha),
            Codec.floatRange(MIN_SIZE, MAX_SIZE).fieldOf("size").forGetter(SmokeSheetOptions::size),
            Codec.intRange(1, MAX_LIFETIME).fieldOf("lifetime").forGetter(SmokeSheetOptions::lifetime),
            Codec.floatRange(MIN_GROWTH, MAX_GROWTH).fieldOf("growth").forGetter(SmokeSheetOptions::growth)
    ).apply(i, SmokeSheetOptions::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, SmokeSheetOptions> STREAM_CODEC = StreamCodec.of(
            (buf, value) -> buf.writeInt(value.rgb).writeFloat(value.alpha).writeFloat(value.size)
                    .writeVarInt(value.lifetime).writeFloat(value.growth),
            buf -> new SmokeSheetOptions(buf.readInt(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readFloat()));

    public SmokeSheetOptions {
        if ((rgb & 0xFF000000) != 0) throw new IllegalArgumentException("Smoke sheet colour must be RGB");
        if (!Float.isFinite(alpha) || alpha < 0 || alpha > 1) throw new IllegalArgumentException("Invalid smoke sheet alpha");
        if (!Float.isFinite(size) || size < MIN_SIZE || size > MAX_SIZE) throw new IllegalArgumentException("Invalid smoke sheet size");
        if (lifetime < 1 || lifetime > MAX_LIFETIME) throw new IllegalArgumentException("Invalid smoke sheet lifetime");
        if (!Float.isFinite(growth) || growth < MIN_GROWTH || growth > MAX_GROWTH)
            throw new IllegalArgumentException("Invalid smoke sheet growth");
    }

    @Override public ParticleType<SmokeSheetOptions> getType() { return EffectParticles.SMOKE_SHEET.get(); }

    /** Smooth expansion (or contraction) across the complete configured lifetime. */
    public float radiusAt(float ageTicks) {
        float t = Math.clamp(ageTicks / lifetime, 0, 1);
        return size * (1 + (growth - 1) * t);
    }

    /** A brief soft appearance and a slow fade across the second half of the animation. */
    public float opacityAt(float ageTicks) {
        if (ageTicks < 0 || ageTicks >= lifetime) return 0;
        float t = ageTicks / lifetime;
        float appear = Math.min(1, (ageTicks + 1) / Math.max(1, lifetime * 0.15f));
        float fade = Math.clamp((1 - t) * 2, 0, 1);
        return alpha * appear * fade;
    }
}
