package com.xxttcrystal.cube_tale_magic_lib.debug;

import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageHelper;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastEndReason;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCastContext;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellDamage;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellChain;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellIndicator;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellInterruptRules;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellProperties;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRarity;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetRule;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetingSpec;
import com.xxttcrystal.cube_tale_magic_lib.registry.ElementTypes;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModDamageTypes;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Development-only spells covering every cast mode and the chain list. Also used by the smoke tests.
 * Never shipped: lives in the {@code debug} source set.
 */
public final class DebugSpells {
    public static final DeferredRegister<Spell> SPELLS = DeferredRegister.create(Spells.REGISTRY_KEY, DebugSpellsMod.ID);
    public static final DeferredRegister<SpellChain> CHAINS = DeferredRegister.create(Spells.CHAIN_REGISTRY_KEY, DebugSpellsMod.ID);

    /** "spell:hook:detail" records, read by smoke controllers. */
    public static final List<String> LOG = new CopyOnWriteArrayList<>();

    public static final DeferredHolder<Spell, Spell> FIRE_BOLT = SPELLS.register("fire_bolt", () -> new DamageSpell(
            "fire_bolt", ModDamageTypes.FIRE, 4,
            SpellProperties.builder(CastMode.INSTANT).manaCost(10).cooldown(40).primaryElement(ElementTypes.FIRE.getKey()).level(1, 5).rarity(SpellRarity.D).build(),
            TargetRule.of(TargetingSpec.entity(16))));
    public static final DeferredHolder<Spell, Spell> THUNDER = SPELLS.register("thunder_strike", () -> new DamageSpell(
            "thunder_strike", ModDamageTypes.LIGHTNING, 6,
            SpellProperties.builder(CastMode.CHANT_RELEASE).manaCost(15).chantTicks(20).cooldown(60)
                    .primaryElement(ElementTypes.LIGHTNING.getKey()).interrupt(SpellInterruptRules.DEFAULT.withDamage(true)).level(2, 3).rarity(SpellRarity.C).build(),
            TargetRule.of(TargetingSpec.entity(16),
                    SpellIndicator.circle(SpellIndicator.Anchor.TARGET, 2.5f, 0xB04A7BFF),
                    SpellIndicator.tether(),
                    SpellIndicator.ring(SpellIndicator.Anchor.CASTER, 16, 0x805A8CFF))));
    public static final DeferredHolder<Spell, Spell> EARTH_SPIKE = SPELLS.register("earth_spike", () -> new DamageSpell(
            "earth_spike", ModDamageTypes.EARTH, 8,
            SpellProperties.builder(CastMode.CHARGE_HOLD).manaCost(12).chantTicks(40).minCharge(0.25).cooldown(20)
                    .primaryElement(ElementTypes.EARTH.getKey()).level(1, 3).rarity(SpellRarity.B).build(),
            TargetRule.of(TargetingSpec.entity(16).optional(), SpellIndicator.line(12, 1.5f, 0xB0C0884C))));
    public static final DeferredHolder<Spell, Spell> WATER_STREAM = SPELLS.register("water_stream", () -> new DamageSpell(
            "water_stream", ModDamageTypes.WATER, 1,
            SpellProperties.builder(CastMode.CONTINUOUS).manaCost(5).chantTicks(100).resolveInterval(10).cooldown(30)
                    .primaryElement(ElementTypes.WATER.getKey()).interrupt(SpellInterruptRules.DEFAULT.withMove(true, 0.75)).level(3, 3).rarity(SpellRarity.A).build(),
            TargetRule.of(TargetingSpec.entity(16).optional(), SpellIndicator.cone(8, 60, 0xB040A0FF))));
    /** Mixed-element example: no primary element, magic damage. */
    public static final DeferredHolder<Spell, Spell> ARCANE_NOVA = SPELLS.register("arcane_nova", () -> new DamageSpell(
            "arcane_nova", ModDamageTypes.MAGIC, 5,
            SpellProperties.builder(CastMode.CHANT_RELEASE).manaCost(20).chantTicks(30).cooldown(80).level(1, 1).rarity(SpellRarity.S).build(),
            TargetRule.of(TargetingSpec.position(20), SpellIndicator.circle(SpellIndicator.Anchor.TARGET, 4, 0xB08A4BE6),
                    SpellIndicator.ring(SpellIndicator.Anchor.CASTER, 20, 0x806FA8FF))));
    public static final DeferredHolder<Spell, Spell> LINK_A = SPELLS.register("link_a", () -> new MarkSpell("link_a"));
    public static final DeferredHolder<Spell, Spell> LINK_B = SPELLS.register("link_b", () -> new MarkSpell("link_b"));
    public static final DeferredHolder<Spell, Spell> LINK_C = SPELLS.register("link_c", () -> new MarkSpell("link_c"));

    /** a -> b (manual 40) -> c (auto 10) -> loop to b; five segments maximum. */
    public static final DeferredHolder<SpellChain, SpellChain> COMBO = CHAINS.register("combo", () -> SpellChain.builder()
            .head(LINK_A).thenManual(LINK_B, 40).thenAuto(LINK_C, 10).loopTo(1).maxSegments(5).cooldown(100).build());

    /** Instant spell with a line indicator; its same-ID chain is cast from the spell bar. */
    public static final DeferredHolder<Spell, Spell> RUSH = SPELLS.register("rush", () -> new MarkSpell("rush", 4,
            TargetRule.of(TargetingSpec.NONE, SpellIndicator.line(3, 2, 0xB07CC8FF))));
    /** rush x3, manual recast accepted 3..10 ticks after the previous segment; mana paid once at the head. */
    public static final DeferredHolder<SpellChain, SpellChain> RUSH_CHAIN = CHAINS.register("rush", () -> SpellChain.builder()
            .head(RUSH).thenManual(RUSH, 3, 10).thenManual(RUSH, 3, 10).maxSegments(3).cooldown(60).build());

    private DebugSpells() {}

    static void register(IEventBus modBus) {
        SPELLS.register(modBus);
        CHAINS.register(modBus);
    }

    public static long count(String prefix) { return LOG.stream().filter(entry -> entry.startsWith(prefix)).count(); }

    static class DamageSpell extends Spell {
        private final String name;
        private final ResourceKey<DamageType> type;
        private final float base;
        private final TargetRule rule;

        DamageSpell(String name, ResourceKey<DamageType> type, float base, SpellProperties properties, TargetRule rule) {
            super(properties);
            this.name = name;
            this.type = type;
            this.base = base;
            this.rule = rule;
        }

        @Override
        public TargetRule targetRule() { return rule; }

        @Override
        public void onResolve(SpellCastContext context) {
            LOG.add(name + ":resolve:" + context.resolveCount() + ":" + String.format(Locale.ROOT, "%.3f", context.charge()));
            var caster = context.caster();
            var source = DamageHelper.source(context.level(), type, null, caster, caster, null);
            float amount = (float) (base * context.power() * Math.max(0.25, context.charge()));
            Entity target = context.targetEntity();
            if (target != null) {
                SpellDamage.hurt(target, source, amount);
            } else if (context.target() instanceof SpellTarget.PositionTarget point) {
                // Area spells hit every living entity within 4 blocks of the chosen point.
                for (var victim : context.level().getEntitiesOfClass(LivingEntity.class,
                        new AABB(point.pos(), point.pos()).inflate(4), entity -> entity != caster && entity.isAlive()))
                    SpellDamage.hurt(victim, source, amount);
            }
        }

        @Override
        public void onChantStart(SpellCastContext context) { LOG.add(name + ":start"); }

        @Override
        public void onComplete(SpellCastContext context, CastEndReason reason) { LOG.add(name + ":end:" + reason); }
    }

    static final class MarkSpell extends Spell {
        private final String name;
        private final TargetRule rule;

        MarkSpell(String name) { this(name, 2, TargetRule.NONE); }

        MarkSpell(String name, double mana, TargetRule rule) {
            super(SpellProperties.builder(CastMode.INSTANT).manaCost(mana).cooldown(15).build());
            this.name = name;
            this.rule = rule;
        }

        @Override
        public TargetRule targetRule() { return rule; }

        @Override
        public void onResolve(SpellCastContext context) {
            int hits = context.data().getInt("hits") + 1;
            context.data().putInt("hits", hits);
            LOG.add(name + ":resolve:" + hits + ":" + context.chain().segment());
        }
    }
}
