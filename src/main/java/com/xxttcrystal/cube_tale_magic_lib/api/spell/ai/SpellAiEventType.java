package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import com.mojang.serialization.Codec;
import java.util.Objects;

/** A named event signal and the codec for its immutable payload. Signals are server-local. */
public record SpellAiEventType<T>(Codec<T> codec) {
    public SpellAiEventType { Objects.requireNonNull(codec); }
}
