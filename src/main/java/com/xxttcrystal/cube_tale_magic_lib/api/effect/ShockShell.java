package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;

public record ShockShell(float startRadius, float endRadius, int duration, Shockwave.Easing easing, float thickness,
                         int startRgb, int endRgb, float startAlpha, float endAlpha, Shockwave.Easing fade) {
    public static final float MAX_RADIUS = 64;
    public static final int MAX_DURATION = 1200;
    public static final StreamCodec<FriendlyByteBuf, ShockShell> STREAM_CODEC =
            StreamCodec.ofMember(ShockShell::write, ShockShell::read);

    public ShockShell {
        if (!(startRadius >= 0 && startRadius <= MAX_RADIUS) || !(endRadius >= 0 && endRadius <= MAX_RADIUS))
            throw new IllegalArgumentException("Shock shell radii must be within 0.." + MAX_RADIUS);
        if (duration < 1 || duration > MAX_DURATION) throw new IllegalArgumentException("Invalid shock shell duration");
        if (!(thickness > 0 && thickness <= MAX_RADIUS)) throw new IllegalArgumentException("Invalid shock shell thickness");
        if (!(startAlpha >= 0 && startAlpha <= 1) || !(endAlpha >= 0 && endAlpha <= 1))
            throw new IllegalArgumentException("Shock shell alpha must be within 0..1");
        startRgb &= 0xFFFFFF;
        endRgb &= 0xFFFFFF;
    }

    public float radius(float t) { return Mth.lerp(easing.apply(t), startRadius, endRadius); }

    public int argb(float t) {
        float k = fade.apply(t);
        int alpha = Math.round(Mth.lerp(k, startAlpha, endAlpha) * 255);
        int red = Math.round(Mth.lerp(k, startRgb >> 16 & 0xFF, endRgb >> 16 & 0xFF));
        int green = Math.round(Mth.lerp(k, startRgb >> 8 & 0xFF, endRgb >> 8 & 0xFF));
        int blue = Math.round(Mth.lerp(k, startRgb & 0xFF, endRgb & 0xFF));
        return alpha << 24 | red << 16 | green << 8 | blue;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeFloat(startRadius).writeFloat(endRadius).writeVarInt(duration).writeEnum(easing).writeFloat(thickness)
                .writeInt(startRgb).writeInt(endRgb).writeFloat(startAlpha).writeFloat(endAlpha).writeEnum(fade);
    }

    private static ShockShell read(FriendlyByteBuf buf) {
        return new ShockShell(buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readEnum(Shockwave.Easing.class),
                buf.readFloat(), buf.readInt(), buf.readInt(), buf.readFloat(), buf.readFloat(), buf.readEnum(Shockwave.Easing.class));
    }

    public static Builder builder() { return new Builder(); }

    public static final class Builder {
        private float startRadius, endRadius = 2.5f, thickness = .24f;
        private int duration = 10;
        private float speed = Float.NaN;
        private Shockwave.Easing easing = Shockwave.Easing.EASE_OUT, fade = Shockwave.Easing.LINEAR;
        private int startRgb = 0xB9793C, endRgb = 0xE7C274;
        private float startAlpha = .68f, endAlpha = 0;

        private Builder() {}

        public Builder radii(float from, float to) { startRadius = from; endRadius = to; return this; }
        public Builder duration(int ticks) { duration = ticks; speed = Float.NaN; return this; }
        public Builder speed(float blocksPerTick) {
            if (!(blocksPerTick > 0)) throw new IllegalArgumentException("Shock shell speed must be positive");
            speed = blocksPerTick;
            return this;
        }
        public Builder easing(Shockwave.Easing easing) { this.easing = easing; return this; }
        public Builder thickness(float blocks) { thickness = blocks; return this; }
        public Builder color(int rgb) { return color(rgb, rgb); }
        public Builder color(int from, int to) { startRgb = from; endRgb = to; return this; }
        public Builder alpha(float alpha) { return alpha(alpha, alpha); }
        public Builder alpha(float from, float to) { startAlpha = from; endAlpha = to; return this; }
        public Builder fade(Shockwave.Easing fade) { this.fade = fade; return this; }

        public ShockShell build() {
            int ticks = Float.isNaN(speed) ? duration : Math.max(1, (int)Math.ceil(Math.abs(endRadius - startRadius) / speed));
            return new ShockShell(startRadius, endRadius, ticks, easing, thickness, startRgb, endRgb, startAlpha, endAlpha, fade);
        }
    }
}
