package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.Objects;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/**
 * A sound resource played at a cast phase. The id names a sound event; ids that are not registered still play when a
 * resource pack's {@code sounds.json} defines them.
 *
 * @param sound sound event id
 * @param volume playback volume (vanilla range semantics: 1 = 16 blocks)
 * @param pitch base pitch
 * @param pitchVariance random pitch spread added in {@code [-variance, +variance]}
 * @param interval ticks between plays for {@link SpellPhase#CHANT_LOOP}; ignored by other phases
 */
public record SpellSound(ResourceLocation sound, float volume, float pitch, float pitchVariance, int interval) {
    public SpellSound {
        Objects.requireNonNull(sound, "sound");
        if (!(volume >= 0) || !(pitch > 0) || !(pitchVariance >= 0)) throw new IllegalArgumentException("volume/pitch");
        if (interval < 1) throw new IllegalArgumentException("interval >= 1");
    }

    public static SpellSound of(ResourceLocation sound) { return new SpellSound(sound, 1, 1, 0, 20); }

    public static SpellSound of(SoundEvent sound) { return of(sound.getLocation()); }

    public static SpellSound of(Holder<SoundEvent> sound) { return of(sound.value().getLocation()); }

    public SpellSound volume(float value) { return new SpellSound(sound, value, pitch, pitchVariance, interval); }

    public SpellSound pitch(float value) { return new SpellSound(sound, volume, value, pitchVariance, interval); }

    public SpellSound pitchVariance(float value) { return new SpellSound(sound, volume, pitch, value, interval); }

    /** Repeat interval for {@link SpellPhase#CHANT_LOOP}. */
    public SpellSound every(int ticks) { return new SpellSound(sound, volume, pitch, pitchVariance, ticks); }

    /** Registered event, or a variable-range event for ids only known to resource packs. */
    public Holder<SoundEvent> resolve() {
        return BuiltInRegistries.SOUND_EVENT.getHolder(sound).<Holder<SoundEvent>>map(h -> h)
                .orElseGet(() -> Holder.direct(SoundEvent.createVariableRangeEvent(sound)));
    }
}
