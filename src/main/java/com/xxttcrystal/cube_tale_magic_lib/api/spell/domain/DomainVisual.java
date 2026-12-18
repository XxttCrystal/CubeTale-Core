package com.xxttcrystal.cube_tale_magic_lib.api.spell.domain;

import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/**
 * Immutable presentation hints; texture, rune and sound paths are independent of gameplay.
 *
 * @param insideSound looping sound id heard by a listener inside the volume, or {@code null}
 * @param outsideSound looping sound id emitted from the boundary point nearest an outside listener, or {@code null}
 */
public record DomainVisual(ResourceLocation texture, int argb, int seed, boolean runes,
                           @Nullable ResourceLocation insideSound, @Nullable ResourceLocation outsideSound,
                           @Nullable GroundFracture fracture, @Nullable GroundRipple ripple) {
    public DomainVisual(ResourceLocation texture, int argb, int seed, boolean runes, ResourceLocation inside, ResourceLocation outside, GroundFracture fracture) {
        this(texture, argb, seed, runes, inside, outside, fracture, null);
    }

    public DomainVisual withRipple(GroundRipple ripple) {
        return new DomainVisual(texture, argb, seed, runes, insideSound, outsideSound, fracture, ripple);
    }
    public DomainVisual {
        Objects.requireNonNull(texture, "texture");
    }

    public DomainVisual(ResourceLocation texture, int argb, int seed, boolean runes, ResourceLocation inside, ResourceLocation outside) {
        this(texture, argb, seed, runes, inside, outside, null);
    }

    public DomainVisual(ResourceLocation texture, int argb, int seed, boolean runes) {
        this(texture, argb, seed, runes, null, null);
    }

    /** Ids name sound events defined by a resource pack's {@code sounds.json}; registration is optional. */
    public DomainVisual withAmbience(@Nullable ResourceLocation inside, @Nullable ResourceLocation outside) {
        return new DomainVisual(texture, argb, seed, runes, inside, outside, fracture, ripple);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Texture", texture.toString());
        tag.putInt("Argb", argb);
        tag.putInt("Seed", seed);
        tag.putBoolean("Runes", runes);
        if (insideSound != null) tag.putString("InsideSound", insideSound.toString());
        if (outsideSound != null) tag.putString("OutsideSound", outsideSound.toString());
        if (fracture != null) tag.put("Fracture", fracture.save());
        if (ripple != null) tag.put("Ripple", ripple.save());
        return tag;
    }

    public static DomainVisual load(CompoundTag tag) {
        return new DomainVisual(ResourceLocation.parse(tag.getString("Texture")), tag.getInt("Argb"),
                tag.getInt("Seed"), tag.getBoolean("Runes"), optional(tag, "InsideSound"), optional(tag, "OutsideSound"),
                tag.contains("Fracture") ? GroundFracture.load(tag.getCompound("Fracture")) : null,
                tag.contains("Ripple") ? GroundRipple.load(tag.getCompound("Ripple")) : null);
    }

    @Nullable
    private static ResourceLocation optional(CompoundTag tag, String key) {
        return tag.contains(key) ? ResourceLocation.tryParse(tag.getString(key)) : null;
    }
}
