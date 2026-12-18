package com.xxttcrystal.cube_tale_magic_lib.debug;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastEndReason;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCastContext;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellChain;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellProperties;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetRule;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.ArrayList;
import java.util.List;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Harmless fixtures for the focused chant cancellation smoke. No projectiles or damage. */
public final class DebugChantSpells {
    private static final DeferredRegister<Spell> SPELLS = DeferredRegister.create(Spells.REGISTRY_KEY, DebugSpellsMod.ID);
    private static final DeferredRegister<SpellChain> CHAINS = DeferredRegister.create(Spells.CHAIN_REGISTRY_KEY, DebugSpellsMod.ID);
    /** Server-thread lifecycle observations; the fixture does not spend resources itself. */
    public static final List<String> LOG = new ArrayList<>();
    public static final DeferredHolder<Spell, Spell> CHANT = SPELLS.register("cancel_chant", () -> new Marker(
            SpellProperties.builder(CastMode.CHANT_RELEASE).manaCost(13).chantTicks(80).cooldown(100).build()));
    public static final DeferredHolder<Spell, Spell> STORED = SPELLS.register("cancel_stored_chant", () -> new Marker(
            SpellProperties.builder(CastMode.CHANT_RELEASE).manaCost(13).chantTicks(80).charges(2, 10).cooldown(100).build()));
    public static final DeferredHolder<Spell, Spell> HEAD = SPELLS.register("cancel_instant_head", () -> new Marker(
            SpellProperties.builder(CastMode.INSTANT).manaCost(7).charges(2, 10).cooldown(100).build()));
    public static final DeferredHolder<Spell, Spell> PLAIN_HEAD = SPELLS.register("cancel_plain_head", () -> new Marker(
            SpellProperties.builder(CastMode.INSTANT).manaCost(7).cooldown(100).build()));
    public static final DeferredHolder<SpellChain, SpellChain> CHANT_HEAD = CHAINS.register("cancel_chant_head", () -> SpellChain.builder()
            .head(STORED).thenManual(HEAD, 0, 400).cooldown(120).build());
    public static final DeferredHolder<SpellChain, SpellChain> UPFRONT = CHAINS.register("cancel_upfront", () -> SpellChain.builder()
            .head(HEAD).thenManual(STORED, 0, 400).cooldown(120).build());
    public static final DeferredHolder<SpellChain, SpellChain> PER_SEGMENT = CHAINS.register("cancel_per_segment", () -> SpellChain.builder()
            .head(HEAD).thenManual(STORED, 0, 400).manaPerSegment().cooldown(120).build());
    public static final DeferredHolder<SpellChain, SpellChain> PLAIN_CHAIN = CHAINS.register("cancel_plain_chain", () -> SpellChain.builder()
            .head(PLAIN_HEAD).thenManual(STORED, 0, 400).cooldown(120).build());

    private DebugChantSpells() {}
    static void register(IEventBus bus) { SPELLS.register(bus); CHAINS.register(bus); }

    private static final class Marker extends Spell {
        Marker(SpellProperties properties) { super(properties); }
        @Override public TargetRule targetRule() { return TargetRule.NONE; }
        @Override public void onResolve(SpellCastContext context) { LOG.add(context.castId() + ":resolve"); }
        @Override public void onComplete(SpellCastContext context, CastEndReason reason) { LOG.add(context.castId() + ":end:" + reason); }
    }
}
