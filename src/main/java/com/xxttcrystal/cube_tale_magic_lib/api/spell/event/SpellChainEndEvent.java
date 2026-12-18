package com.xxttcrystal.cube_tale_magic_lib.api.spell.event;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellChain;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;

/** Posted on the server when a chain closes; the chain cooldown has already been applied. */
public final class SpellChainEndEvent extends Event {
    public enum Reason { COMPLETED, TIMEOUT, SEGMENT_LIMIT, CANCELLED, INTERRUPTED }

    private final LivingEntity caster;
    private final Holder<SpellChain> chain;
    private final int segments;
    private final Reason reason;

    public SpellChainEndEvent(LivingEntity caster, Holder<SpellChain> chain, int segments, Reason reason) {
        this.caster = caster;
        this.chain = chain;
        this.segments = segments;
        this.reason = reason;
    }

    public LivingEntity caster() { return caster; }
    public Holder<SpellChain> chain() { return chain; }
    /** Segments that took effect. */
    public int segments() { return segments; }
    public Reason reason() { return reason; }
}
