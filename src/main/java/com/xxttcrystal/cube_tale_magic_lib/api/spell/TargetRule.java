package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;

/**
 * A spell's target rule: how the target is acquired and locked, and how the cast is shown (MOBA-style indicators).
 * Returned by {@link Spell#targetRule()}; it is read on the server for acquisition and lock validation and on the
 * client for indicators, so it must not depend on per-cast state.
 *
 * @param targeting acquisition and lock policy
 * @param indicators ground indicators drawn while chanting
 * @param selector optional custom acquisition; {@code null} result falls back to the default look-ray selection
 */
public record TargetRule(TargetingSpec targeting, List<SpellIndicator> indicators, @Nullable Selector selector) {
    /** No target, no indicator. */
    public static final TargetRule NONE = new TargetRule(TargetingSpec.NONE, List.of(), null);
    /** The caster itself, no indicator. */
    public static final TargetRule SELF = new TargetRule(TargetingSpec.SELF, List.of(), null);

    @FunctionalInterface
    public interface Selector {
        /** Server-side custom target choice; return {@code null} to use {@link TargetSelector#acquire}. */
        @Nullable
        SpellTarget select(SpellCastContext context);
    }

    public TargetRule {
        Objects.requireNonNull(targeting, "targeting");
        indicators = List.copyOf(indicators);
    }

    public static TargetRule of(TargetingSpec targeting, SpellIndicator... indicators) {
        return new TargetRule(targeting, List.of(indicators), null);
    }

    public TargetRule withIndicators(SpellIndicator... value) { return new TargetRule(targeting, List.of(value), selector); }

    public TargetRule withSelector(Selector value) { return new TargetRule(targeting, indicators, value); }
}
