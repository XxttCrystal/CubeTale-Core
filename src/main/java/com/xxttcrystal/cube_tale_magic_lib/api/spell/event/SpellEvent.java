package com.xxttcrystal.cube_tale_magic_lib.api.spell.event;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastEndReason;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCastContext;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/** Spell lifecycle events, posted on {@code NeoForge.EVENT_BUS} on the logical server. */
public abstract class SpellEvent extends Event {
    private final SpellCastContext context;

    protected SpellEvent(SpellCastContext context) { this.context = context; }

    public SpellCastContext context() { return context; }

    /** After generic and spell checks, before the chant starts. Cancel to reject with {@code EVENT_CANCELLED}. */
    public static final class PreCast extends SpellEvent implements ICancellableEvent {
        public PreCast(SpellCastContext context) { super(context); }
    }

    /** Accepted cast is now active, including an instant cast. Informational. */
    public static final class Started extends SpellEvent {
        public Started(SpellCastContext context) { super(context); }
    }

    /** Effect ran and its resource payment succeeded. Informational, unlike the cancellable Resolve gate. */
    public static final class Resolved extends SpellEvent {
        public Resolved(SpellCastContext context) { super(context); }
    }

    /** Every chant tick after {@code canContinue}. Cancel to interrupt with {@code INTERRUPTED_CONDITION}. */
    public static final class ChantTick extends SpellEvent implements ICancellableEvent {
        public ChantTick(SpellCastContext context) { super(context); }
    }

    /** Before each resolve. Mana cost is mutable; cancel to skip this resolve and end the cast. */
    public static final class Resolve extends SpellEvent implements ICancellableEvent {
        private double manaCost;

        public Resolve(SpellCastContext context, double manaCost) {
            super(context);
            this.manaCost = manaCost;
        }

        public double manaCost() { return manaCost; }

        public void setManaCost(double value) {
            if (!(value >= 0) || Double.isInfinite(value)) throw new IllegalArgumentException("mana cost");
            manaCost = value;
        }
    }

    /** After {@code onComplete}; informational. */
    public static final class End extends SpellEvent {
        private final CastEndReason reason;

        public End(SpellCastContext context, CastEndReason reason) {
            super(context);
            this.reason = reason;
        }

        public CastEndReason reason() { return reason; }
    }
}
