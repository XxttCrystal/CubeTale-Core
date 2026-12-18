package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import java.util.Objects;
import java.util.UUID;
import javax.annotation.Nullable;

/** Timestamped occurrence; the controller owns retention and never persists event history. */
public record SpellAiSignal<T>(SpellAiEventType<T> type, T payload, long gameTime, @Nullable UUID related) {
    public SpellAiSignal { Objects.requireNonNull(type); Objects.requireNonNull(payload); }
}
