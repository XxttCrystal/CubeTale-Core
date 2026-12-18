package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Immutable look of one shockwave ring: a band of {@code width} blocks whose middle moves from {@code startRadius} to
 * {@code endRadius} over {@code duration} ticks. A larger end radius spreads from the inside out, a smaller one from
 * the outside in. Colour (RGB) and alpha are interpolated separately over the life, shaped by {@code fade}; equal
 * endpoints keep them fixed. Visual only: spawn it with {@link Shockwaves}, gameplay is up to the caller.
 *
 * @param pixelsPerBlock {@link Style#PIXEL}: pixel density of the auto-drawn pixel circle, 0 for a smooth ring
 * @param frames         {@link Style#SPRITE}: textures played over the life, multiplied by the colour (white keeps the
 *                       texture colours)
 */
public record Shockwave(float startRadius, float endRadius, int duration, Easing easing, float width,
                        int startRgb, int endRgb, float startAlpha, float endAlpha, Easing fade,
                        Style style, int pixelsPerBlock, List<ResourceLocation> frames, Blend blend,
                        boolean edgeShading) {
    public static final float MAX_RADIUS = 64;
    public static final int MAX_DURATION = 1200, MAX_FRAMES = 32, MAX_PIXELS_PER_BLOCK = 64;
    /** Radius of the ring inside the vanilla sonic boom frames, as a fraction of the half texture. */
    public static final float SPRITE_RING_FRACTION = 0.875f;
    public static final StreamCodec<FriendlyByteBuf, Shockwave> STREAM_CODEC = StreamCodec.ofMember(Shockwave::write, Shockwave::read);

    public enum Style {
        /** Ring computed per pixel and snapped to a pixel grid centred on the wave. */
        PIXEL,
        /** Texture frames (for example vanilla {@code sonic_boom_*}) scaled so their ring matches the radius. */
        SPRITE
    }

    public enum Blend { ALPHA, ADDITIVE }

    public enum Easing {
        LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT;

        public float apply(float t) {
            t = Mth.clamp(t, 0, 1);
            return switch (this) {
                case LINEAR -> t;
                case EASE_IN -> t * t * t;
                case EASE_OUT -> 1 - (1 - t) * (1 - t) * (1 - t);
                case EASE_IN_OUT -> t < 0.5f ? 4 * t * t * t : 1 - (float) Math.pow(-2 * t + 2, 3) / 2;
            };
        }
    }

    public Shockwave {
        if (!(startRadius >= 0 && startRadius <= MAX_RADIUS) || !(endRadius >= 0 && endRadius <= MAX_RADIUS))
            throw new IllegalArgumentException("Shockwave radii must be within 0.." + MAX_RADIUS);
        if (duration < 1 || duration > MAX_DURATION) throw new IllegalArgumentException("Shockwave duration must be 1.." + MAX_DURATION);
        if (!(width > 0 && width <= MAX_RADIUS)) throw new IllegalArgumentException("Shockwave width must be positive");
        if (!(startAlpha >= 0 && startAlpha <= 1) || !(endAlpha >= 0 && endAlpha <= 1))
            throw new IllegalArgumentException("Shockwave alpha must be within 0..1");
        if (pixelsPerBlock < 0 || pixelsPerBlock > MAX_PIXELS_PER_BLOCK)
            throw new IllegalArgumentException("Shockwave pixelsPerBlock must be 0.." + MAX_PIXELS_PER_BLOCK);
        frames = List.copyOf(frames);
        if (style == Style.SPRITE && (frames.isEmpty() || frames.size() > MAX_FRAMES))
            throw new IllegalArgumentException("Sprite shockwaves need 1.." + MAX_FRAMES + " frames");
        startRgb &= 0xFFFFFF;
        endRgb &= 0xFFFFFF;
    }

    /** True when the ring travels from the inside out. */
    public boolean outward() { return endRadius >= startRadius; }

    /** Ring radius at life fraction {@code t} (0..1). */
    public float radius(float t) { return Mth.lerp(easing.apply(t), startRadius, endRadius); }

    /** ARGB colour at life fraction {@code t} (0..1). */
    public int argb(float t) {
        float k = fade.apply(t);
        int alpha = Math.round(Mth.lerp(k, startAlpha, endAlpha) * 255);
        int red = Math.round(Mth.lerp(k, startRgb >> 16 & 0xFF, endRgb >> 16 & 0xFF));
        int green = Math.round(Mth.lerp(k, startRgb >> 8 & 0xFF, endRgb >> 8 & 0xFF));
        int blue = Math.round(Mth.lerp(k, startRgb & 0xFF, endRgb & 0xFF));
        return alpha << 24 | red << 16 | green << 8 | blue;
    }

    /** Sprite frame at life fraction {@code t}; empty list styles return null. */
    public ResourceLocation frame(float t) {
        if (frames.isEmpty()) return null;
        return frames.get(Math.min(frames.size() - 1, (int) (Mth.clamp(t, 0, 1) * frames.size())));
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeFloat(startRadius).writeFloat(endRadius).writeVarInt(duration);
        buf.writeEnum(easing).writeFloat(width);
        buf.writeInt(startRgb).writeInt(endRgb).writeFloat(startAlpha).writeFloat(endAlpha).writeEnum(fade);
        buf.writeEnum(style).writeVarInt(pixelsPerBlock);
        buf.writeVarInt(frames.size());
        frames.forEach(buf::writeResourceLocation);
        buf.writeEnum(blend).writeBoolean(edgeShading);
    }

    private static Shockwave read(FriendlyByteBuf buf) {
        float start = buf.readFloat(), end = buf.readFloat();
        int duration = buf.readVarInt();
        Easing easing = buf.readEnum(Easing.class);
        float width = buf.readFloat();
        int startRgb = buf.readInt(), endRgb = buf.readInt();
        float startAlpha = buf.readFloat(), endAlpha = buf.readFloat();
        Easing fade = buf.readEnum(Easing.class);
        Style style = buf.readEnum(Style.class);
        int pixels = buf.readVarInt();
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_FRAMES) throw new IllegalArgumentException("Too many shockwave frames: " + count);
        List<ResourceLocation> frames = new ArrayList<>(count);
        for (int i = 0; i < count; i++) frames.add(buf.readResourceLocation());
        return new Shockwave(start, end, duration, easing, width, startRgb, endRgb, startAlpha, endAlpha, fade, style,
                pixels, frames, buf.readEnum(Blend.class), buf.readBoolean());
    }

    public static Builder builder() { return new Builder(); }

    /** Defaults: pixel ring spreading 0.5 → 4 blocks in 16 ticks (ease out), 0.4 wide, white fading out. */
    public static final class Builder {
        private float startRadius = 0.5f, endRadius = 4;
        private int duration = 16;
        private float speed = Float.NaN;
        private Easing easing = Easing.EASE_OUT, fade = Easing.LINEAR;
        private float width = 0.4f;
        private int startRgb = 0xFFFFFF, endRgb = 0xFFFFFF;
        private float startAlpha = 0.9f, endAlpha = 0;
        private Style style = Style.PIXEL;
        private int pixelsPerBlock = 8;
        private List<ResourceLocation> frames = List.of();
        private Blend blend = Blend.ALPHA;
        private boolean edgeShading = true;

        private Builder() {}

        /** Spread from the inside out; {@code from} ≤ {@code to}. */
        public Builder outward(float from, float to) {
            if (from > to) throw new IllegalArgumentException("Outward shockwave needs from <= to");
            startRadius = from;
            endRadius = to;
            return this;
        }

        /** Contract from the outside in; {@code from} ≥ {@code to}. */
        public Builder inward(float from, float to) {
            if (from < to) throw new IllegalArgumentException("Inward shockwave needs from >= to");
            startRadius = from;
            endRadius = to;
            return this;
        }

        public Builder duration(int ticks) {
            duration = ticks;
            speed = Float.NaN;
            return this;
        }

        /** Average spread speed in blocks per tick; the duration is derived from the radius range at build time. */
        public Builder speed(float blocksPerTick) {
            if (!(blocksPerTick > 0)) throw new IllegalArgumentException("Shockwave speed must be positive");
            speed = blocksPerTick;
            return this;
        }

        /** How the radius moves over the life (default ease out: fast start, slowing at the end). */
        public Builder easing(Easing easing) {
            this.easing = easing;
            return this;
        }

        public Builder width(float blocks) {
            width = blocks;
            return this;
        }

        /** Fixed RGB colour. */
        public Builder color(int rgb) { return color(rgb, rgb); }

        /** Colour changing from {@code from} to {@code to} (RGB) over the life. */
        public Builder color(int from, int to) {
            startRgb = from;
            endRgb = to;
            return this;
        }

        /** Fixed opacity, 0..1. */
        public Builder alpha(float alpha) { return alpha(alpha, alpha); }

        /** Opacity changing from {@code from} to {@code to} over the life. */
        public Builder alpha(float from, float to) {
            startAlpha = from;
            endAlpha = to;
            return this;
        }

        /** How colour and alpha move from start to end (default linear). */
        public Builder fade(Easing fade) {
            this.fade = fade;
            return this;
        }

        /** Auto-drawn pixel circle with {@code pixelsPerBlock} pixels per block (16 matches block textures). */
        public Builder pixel(int pixelsPerBlock) {
            style = Style.PIXEL;
            this.pixelsPerBlock = pixelsPerBlock;
            frames = List.of();
            return this;
        }

        /** Smooth, non-pixelated ring. */
        public Builder smooth() { return pixel(0); }

        /** Texture frames played over the life, each a full texture path (e.g. {@code minecraft:textures/particle/...}). */
        public Builder sprite(List<ResourceLocation> frames) {
            style = Style.SPRITE;
            this.frames = List.copyOf(frames);
            return this;
        }

        /** Vanilla warden sonic boom ring frames 9..12 (thick to thin); the cyan texture is multiplied by the colour. */
        public Builder vanillaSonicBoom() {
            List<ResourceLocation> frames = new ArrayList<>();
            for (int i = 9; i <= 12; i++) frames.add(ResourceLocation.withDefaultNamespace("textures/particle/sonic_boom_" + i + ".png"));
            return sprite(frames);
        }

        public Builder blend(Blend blend) {
            this.blend = blend;
            return this;
        }

        /** Additive light instead of alpha blending. */
        public Builder additive() { return blend(Blend.ADDITIVE); }

        /** Three-step shading across the band: faint trailing edge, bright leading edge (default on). */
        public Builder edgeShading(boolean on) {
            edgeShading = on;
            return this;
        }

        public Shockwave build() {
            int ticks = Float.isNaN(speed) ? duration : Math.max(1, (int) Math.ceil(Math.abs(endRadius - startRadius) / speed));
            return new Shockwave(startRadius, endRadius, ticks, easing, width, startRgb, endRgb, startAlpha, endAlpha,
                    fade, style, pixelsPerBlock, frames, blend, edgeShading);
        }
    }
}
