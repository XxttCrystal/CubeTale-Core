package com.xxttcrystal.cube_tale_magic_lib.debug;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCastContext;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellChain;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellIndicator;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellProperties;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetRule;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetingSpec;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Harmless indicator fixtures: only the development source set loads these spells. */
public final class DebugIndicatorSpells {
    private static final DeferredRegister<Spell> SPELLS = DeferredRegister.create(Spells.REGISTRY_KEY, DebugSpellsMod.ID);
    private static final DeferredRegister<SpellChain> CHAINS = DeferredRegister.create(Spells.CHAIN_REGISTRY_KEY, DebugSpellsMod.ID);

    public static final DeferredHolder<Spell, Spell> TARGET = SPELLS.register("indicator_target", () -> fixture(
            SpellProperties.builder(CastMode.CHANT_RELEASE).manaCost(10).chantTicks(160).cooldown(60).build(),
            TargetRule.of(TargetingSpec.entity(12),
                    SpellIndicator.sphere(SpellIndicator.Anchor.TARGET, 2.5f, 0xA04C9DFF),
                    SpellIndicator.ring(SpellIndicator.Anchor.CASTER, 12, 0x9069A0FF), SpellIndicator.tether())));
    public static final DeferredHolder<Spell, Spell> RECT = SPELLS.register("indicator_rect", () -> fixture(
            SpellProperties.builder(CastMode.INSTANT).manaCost(5).cooldown(60).build(),
            TargetRule.of(TargetingSpec.NONE, SpellIndicator.line(6, 3, 0xA07CC8FF))));
    public static final DeferredHolder<Spell, Spell> SELF = SPELLS.register("indicator_self", () -> fixture(
            SpellProperties.builder(CastMode.INSTANT).build(),
            TargetRule.of(TargetingSpec.SELF, SpellIndicator.circle(SpellIndicator.Anchor.TARGET, 3, 0xA06CE6B4))));
    public static final DeferredHolder<Spell, Spell> GROUND = SPELLS.register("indicator_ground", () -> fixture(
            SpellProperties.builder(CastMode.INSTANT).build(),
            TargetRule.of(TargetingSpec.ground(12), SpellIndicator.circle(SpellIndicator.Anchor.TARGET, 2, 0xA0E6BB6C))));
    public static final DeferredHolder<Spell, Spell> CHARGED = SPELLS.register("indicator_charged", () -> fixture(
            SpellProperties.builder(CastMode.INSTANT).manaCost(2).charges(2, 20).cooldown(200).build(),
            TargetRule.of(TargetingSpec.NONE, SpellIndicator.line(4, 2, 0xA0AA8CFF))));
    public static final DeferredHolder<Spell, Spell> HEAD = SPELLS.register("indicator_chain", () -> fixture(
            SpellProperties.builder(CastMode.INSTANT).manaCost(20).charges(1, 12).cooldown(200).build(),
            TargetRule.of(TargetingSpec.NONE, SpellIndicator.line(3, 2, 0xA07CC8FF))));
    public static final DeferredHolder<Spell, Spell> NEXT = SPELLS.register("indicator_next", () -> fixture(
            SpellProperties.builder(CastMode.INSTANT).manaCost(80).build(),
            TargetRule.of(TargetingSpec.NONE, SpellIndicator.line(6, 3, 0xA0E6BB6C))));
    public static final DeferredHolder<SpellChain, SpellChain> CHAIN = CHAINS.register("indicator_chain", () -> SpellChain.builder()
            .head(HEAD).thenManual(NEXT, 40, 120).cooldown(200).build());
    public static final DeferredHolder<Spell, Spell> EXCLUSIVE_HEAD = SPELLS.register("indicator_exclusive", () -> fixture(
            SpellProperties.builder(CastMode.INSTANT).build(), TargetRule.of(TargetingSpec.NONE,
                    SpellIndicator.line(3, 2, 0xA0FF8C88))));
    public static final DeferredHolder<SpellChain, SpellChain> EXCLUSIVE = CHAINS.register("indicator_exclusive", () -> SpellChain.builder()
            .head(EXCLUSIVE_HEAD).thenManual(NEXT, 40, 120).exclusive().build());

    private DebugIndicatorSpells() {}

    static void register(IEventBus bus) {
        SPELLS.register(bus);
        CHAINS.register(bus);
    }

    private static Spell fixture(SpellProperties properties, TargetRule rule) {
        return new Spell(properties) {
            @Override public TargetRule targetRule() { return rule; }
            @Override public void onResolve(SpellCastContext context) {}
        };
    }
}
