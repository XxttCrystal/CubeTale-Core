package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;

/**
 * Singly linked list of registered spells, cast as one multi-stage spell (Iron's recast, generalised).
 *
 * <p>Node 0 is the head. After a segment resolves, the chain moves to {@link Node#next()}:
 * {@link Advance#MANUAL} waits up to {@link Node#ticks()} for the caster to cast the chain again,
 * {@link Advance#AUTO} casts the next node automatically after {@link Node#ticks()}. {@code next} may point
 * back to an earlier node to form a loop; {@link #maxSegments()} bounds the total segments.
 * Segment spells skip their own cooldowns; {@link #effectiveCooldown()} is applied to the chain and its head
 * spell once, when the chain ends. A head with stored charges instead spends one layer for the whole chain at its
 * first effect and uses {@link #effectiveCooldown()} as the per-layer recovery time. With {@link #upfrontMana()} (the default) the head segment pays its spell's cost
 * for the whole chain and later segments cost nothing.
 *
 * <p>With {@link #allowOtherSpells()} (the default) the caster may cast other single spells while the chain waits for
 * a MANUAL recast; the window keeps running and the chain can still be continued before its deadline.
 * {@link Builder#exclusive()} blocks other spells for the whole wait instead.
 */
public record SpellChain(List<Node> nodes, int maxSegments, int cooldownTicks, boolean upfrontMana, boolean allowOtherSpells) {
    public static final int END = -1;

    /** How the chain moves from the previous segment into this node. */
    public enum Advance { MANUAL, AUTO }

    /**
     * @param spell spell cast at this node
     * @param advance how this node is entered after the previous segment
     * @param ticks recast window for MANUAL, delay for AUTO; ignored for the head
     * @param minTicks MANUAL only: ticks after the previous segment before a recast is accepted
     * @param next following node index or {@link #END}
     */
    public record Node(Holder<Spell> spell, Advance advance, int ticks, int minTicks, int next) {
        public Node {
            Objects.requireNonNull(spell, "spell");
            Objects.requireNonNull(advance, "advance");
            if (ticks < 0) throw new IllegalArgumentException("ticks");
            if (minTicks < 0 || (advance == Advance.MANUAL && minTicks > ticks))
                throw new IllegalArgumentException("minTicks must be within 0..ticks");
        }

        public Node(Holder<Spell> spell, Advance advance, int ticks, int next) { this(spell, advance, ticks, 0, next); }
    }

    public SpellChain(List<Node> nodes, int maxSegments, int cooldownTicks) { this(nodes, maxSegments, cooldownTicks, true, true); }

    public SpellChain(List<Node> nodes, int maxSegments, int cooldownTicks, boolean upfrontMana) {
        this(nodes, maxSegments, cooldownTicks, upfrontMana, true);
    }

    public SpellChain {
        nodes = List.copyOf(nodes);
        if (nodes.isEmpty()) throw new IllegalArgumentException("empty chain");
        if (maxSegments < 1 || cooldownTicks < -1) throw new IllegalArgumentException("maxSegments >= 1, cooldown >= -1");
        for (Node node : nodes) {
            if (node.next() != END && (node.next() < 0 || node.next() >= nodes.size()))
                throw new IllegalArgumentException("chain node points outside the chain: " + node.next());
        }
    }

    public Node head() { return nodes.getFirst(); }

    /** Chain cooldown; {@code -1} in the record means the head spell's configured cooldown. */
    public int effectiveCooldown() {
        return cooldownTicks >= 0 ? cooldownTicks : head().spell().value().properties().cooldownTicks();
    }
    public Node node(int index) { return nodes.get(index); }

    @Nullable
    public ResourceLocation id() { return Spells.CHAIN_REGISTRY.getKey(this); }

    public static Builder builder() { return new Builder(); }

    /** Nodes are appended in order and link to the next appended node unless {@link #loopTo} or {@link #end} is used. */
    public static final class Builder {
        private final List<Node> nodes = new ArrayList<>();
        private int maxSegments = 64;
        private int cooldown = -1;
        private boolean upfrontMana = true;
        private boolean allowOtherSpells = true;
        private int pendingNext = Integer.MIN_VALUE;

        private Builder() {}

        public Builder head(Holder<Spell> spell) { return add(spell, Advance.MANUAL, 0, 0); }
        public Builder thenManual(Holder<Spell> spell, int windowTicks) { return add(spell, Advance.MANUAL, windowTicks, 0); }
        /** Recast accepted from {@code minTicks} after the previous segment until {@code windowTicks} after it. */
        public Builder thenManual(Holder<Spell> spell, int minTicks, int windowTicks) {
            return add(spell, Advance.MANUAL, windowTicks, minTicks);
        }
        public Builder thenAuto(Holder<Spell> spell, int delayTicks) { return add(spell, Advance.AUTO, delayTicks, 0); }

        /** The last appended node loops back to {@code index}. */
        public Builder loopTo(int index) { pendingNext = index; return this; }
        public Builder maxSegments(int value) { maxSegments = value; return this; }
        /** Chain cooldown; defaults to the head spell's cooldown at build time. */
        public Builder cooldown(int ticks) { cooldown = ticks; return this; }
        /** Every segment pays its own spell's mana cost instead of the head paying once for the chain. */
        public Builder manaPerSegment() { upfrontMana = false; return this; }
        /** Other spells are rejected with {@link CastFailure#CHAIN_BUSY} until the chain ends. */
        public Builder exclusive() { allowOtherSpells = false; return this; }

        private Builder add(Holder<Spell> spell, Advance advance, int ticks, int minTicks) {
            if (pendingNext != Integer.MIN_VALUE) throw new IllegalStateException("loopTo must be the last link");
            if (!nodes.isEmpty()) {
                Node last = nodes.removeLast();
                nodes.add(new Node(last.spell(), last.advance(), last.ticks(), last.minTicks(), nodes.size() + 1));
            }
            nodes.add(new Node(spell, nodes.isEmpty() ? Advance.MANUAL : advance, ticks, minTicks, END));
            return this;
        }

        public SpellChain build() {
            List<Node> result = new ArrayList<>(nodes);
            if (pendingNext != Integer.MIN_VALUE) {
                Node last = result.removeLast();
                result.add(new Node(last.spell(), last.advance(), last.ticks(), last.minTicks(), pendingNext));
            }
            return new SpellChain(result, maxSegments, cooldown, upfrontMana, allowOtherSpells);
        }
    }
}
