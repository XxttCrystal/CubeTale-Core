package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * A coloured screen flash followed by a frozen view fading over the live world. All durations are measured from
 * the start, in ticks: {@code holdTicks} keeps full flash opacity, {@code flashTicks} ends the flash and
 * {@code afterimageTicks} ends the frozen view. This visual state is transient and is never persisted.
 */
public record ScreenFlash(int holdTicks, int flashTicks, int afterimageTicks, int rgb,
                          float intensity, float afterimageIntensity) {
    public static final int MAX_DURATION_TICKS = 600;
    public static final ScreenFlash DEFAULT = new ScreenFlash(3, 20, 40, 0xFFFFFF, 1, 0.65f);
    public static final StreamCodec<FriendlyByteBuf, ScreenFlash> STREAM_CODEC = StreamCodec.ofMember(
            (flash, buf) -> buf.writeVarInt(flash.holdTicks).writeVarInt(flash.flashTicks)
                    .writeVarInt(flash.afterimageTicks).writeInt(flash.rgb)
                    .writeFloat(flash.intensity).writeFloat(flash.afterimageIntensity),
            buf -> new ScreenFlash(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readInt(),
                    buf.readFloat(), buf.readFloat()));

    public ScreenFlash {
        if (holdTicks < 0 || flashTicks < holdTicks || flashTicks > MAX_DURATION_TICKS
                || afterimageTicks < 0 || afterimageTicks > MAX_DURATION_TICKS)
            throw new IllegalArgumentException("Invalid screen flash duration");
        if ((rgb & 0xFF000000) != 0) throw new IllegalArgumentException("Screen flash colour must be RGB");
        if (!Float.isFinite(intensity) || intensity < 0 || intensity > 1
                || !Float.isFinite(afterimageIntensity) || afterimageIntensity < 0 || afterimageIntensity > 1)
            throw new IllegalArgumentException("Screen flash opacity must be between zero and one");
    }

    public int durationTicks() { return Math.max(flashTicks, afterimageTicks); }

    public float flashOpacity(float ageTicks) {
        if (ageTicks < 0 || ageTicks >= flashTicks) return 0;
        if (ageTicks <= holdTicks) return intensity;
        return intensity * (flashTicks - ageTicks) / (flashTicks - holdTicks);
    }

    public float afterimageOpacity(float ageTicks) {
        if (ageTicks < 0 || ageTicks >= afterimageTicks) return 0;
        return afterimageIntensity * (1 - ageTicks / afterimageTicks);
    }
}
