package com.xxttcrystal.cube_tale_magic_lib.debug;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastEndReason;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCastContext;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellChain;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellProperties;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetRule;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Harmless stored-charge fixtures. Development source set only, never part of the library artifact. */
public final class DebugChargeSpells {
    private static final DeferredRegister<Spell> SPELLS = DeferredRegister.create(Spells.REGISTRY_KEY, DebugSpellsMod.ID);
    private static final DeferredRegister<SpellChain> CHAINS = DeferredRegister.create(Spells.CHAIN_REGISTRY_KEY, DebugSpellsMod.ID);

    public static final DeferredHolder<Spell, Spell> ORB = SPELLS.register("stored_orb", () -> new Marker("stored_orb",
            SpellProperties.builder(CastMode.INSTANT).manaCost(2).charges(3, 6).cooldown(60).noBook().build()));
    public static final DeferredHolder<Spell, Spell> CHANT = SPELLS.register("stored_chant", () -> new Marker("stored_chant",
            SpellProperties.builder(CastMode.CHANT_RELEASE).manaCost(2).chantTicks(12).charges(2, 6).cooldown(60).build()));
    public static final DeferredHolder<Spell, Spell> HOLD = SPELLS.register("stored_hold", () -> new Marker("stored_hold",
            SpellProperties.builder(CastMode.CHARGE_HOLD).manaCost(2).chantTicks(12).minCharge(.5).charges(2, 6).cooldown(60).build()));
    public static final DeferredHolder<Spell, Spell> CHANNEL = SPELLS.register("stored_channel", () -> new Marker("stored_channel",
            SpellProperties.builder(CastMode.CONTINUOUS).manaCost(1).resolveInterval(3).charges(3, 6).cooldown(200).build()));
    public static final DeferredHolder<Spell, Spell> CHAIN_HEAD = SPELLS.register("stored_combo", () -> new Marker("stored_combo",
            SpellProperties.builder(CastMode.INSTANT).manaCost(2).charges(2, 6).cooldown(60).build()));
    public static final DeferredHolder<SpellChain, SpellChain> COMBO = CHAINS.register("stored_combo", () -> SpellChain.builder()
            .head(CHAIN_HEAD).thenManual(CHAIN_HEAD, 2, 8).cooldown(100).build());
    public static final DeferredHolder<SpellChain, SpellChain> CHANT_COMBO = CHAINS.register("stored_chant_combo", () -> SpellChain.builder()
            .head(CHANT).thenManual(CHAIN_HEAD, 2, 8).build());

    private DebugChargeSpells() {}

    static void register(IEventBus bus) {
        SPELLS.register(bus);
        CHAINS.register(bus);
    }

    private static final class Marker extends Spell {
        private final String name;

        Marker(String name, SpellProperties properties) { super(properties); this.name = name; }
        @Override public TargetRule targetRule() { return TargetRule.NONE; }
        @Override public void onResolve(SpellCastContext context) { DebugSpells.LOG.add(name + ":resolve:" + context.resolveCount()); }
        @Override public void onComplete(SpellCastContext context, CastEndReason reason) { DebugSpells.LOG.add(name + ":end:" + reason); }
    }
}
