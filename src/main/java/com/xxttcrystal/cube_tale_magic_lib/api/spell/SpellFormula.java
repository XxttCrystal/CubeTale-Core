package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import com.xxttcrystal.cube_tale_magic_lib.api.combat.OffensiveSnapshot;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;

/**
 * A spell value as an expression of constants, the spell level and attributes. The same formula computes the effect
 * and shows it in descriptions, so text and gameplay never drift apart:
 * <ul>
 * <li>{@link Env#registered}: attribute defaults and the lowest spell level (the codex's default view).</li>
 * <li>{@link Env#of(LivingEntity, Spell)}: a caster's or viewer's actual values (Shift in the codex).</li>
 * <li>{@link #describe()}: the expression with translated attribute names (Ctrl in the codex).</li>
 * </ul>
 * Build with {@link #constant}, {@link #level}, {@link #attribute} and {@link #plus}/{@link #minus}/{@link #times}/
 * {@link #div}, e.g. {@code constant(2).plus(level().div(4)).plus(attribute("spell_power").times(2))}.
 */
public sealed interface SpellFormula {
    /** Values a formula reads. */
    interface Env {
        int level();

        double attribute(Holder<Attribute> attribute);

        /** Attribute defaults and the spell's lowest level. */
        static Env registered(Spell spell) {
            return registered(spell, spell.properties().level());
        }

        /** Attribute defaults with the explicit level of a carried spell. */
        static Env registered(Spell spell, int level) {
            return new Env() {
                public int level() { return level; }
                public double attribute(Holder<Attribute> attribute) { return attribute.value().getDefaultValue(); }
            };
        }

        /** The entity's attributes and its level of the spell; registered values when {@code entity} is null. */
        static Env of(@Nullable LivingEntity entity, Spell spell) {
            return of(entity, spell, entity == null ? spell.properties().level() : SpellCaster.level(entity, spell));
        }

        static Env of(@Nullable LivingEntity entity, Spell spell, int level) {
            if (entity == null) return registered(spell, level);
            return new Env() {
                public int level() { return level; }
                public double attribute(Holder<Attribute> attribute) { return value(entity, attribute); }
            };
        }

        static Env offensive(OffensiveSnapshot snapshot, int level) {
            return new Env() {
                public int level() { return level; }
                public double attribute(Holder<Attribute> attribute) {
                    return attribute.unwrapKey().map(key -> {
                        String path = key.location().getPath();
                        return attribute.equals(ModAttributes.all().get(path)) ? snapshot.value(path) : attribute.value().getDefaultValue();
                    }).orElseGet(() -> attribute.value().getDefaultValue());
                }
            };
        }

        /** The cast's fixed level and the caster's attributes. */
        static Env of(SpellCastContext context) {
            LivingEntity caster = context.caster();
            int level = context.spellLevel();
            return new Env() {
                public int level() { return level; }
                public double attribute(Holder<Attribute> attribute) { return value(caster, attribute); }
            };
        }

        private static double value(LivingEntity entity, Holder<Attribute> attribute) {
            double value = entity.getAttributes().hasAttribute(attribute) ? entity.getAttributeValue(attribute)
                    : attribute.value().getDefaultValue();
            return Double.isFinite(value) ? value : attribute.value().getDefaultValue();
        }
    }

    double evaluate(Env env);

    /** Expression text, e.g. "2 + 等级 ÷ 4 + 法术强度 × 2". */
    MutableComponent describe();

    // ---------------------------------------------------------------- factories

    static SpellFormula constant(double value) { return new Constant(value); }

    static SpellFormula level() { return Level.INSTANCE; }

    static SpellFormula attribute(Holder<Attribute> attribute) { return new AttributeValue(attribute); }

    /** One of this library's attributes by path, e.g. {@code spell_power} or {@code fire_power}. */
    static SpellFormula attribute(String path) { return new AttributeValue(ModAttributes.get(path)); }

    default SpellFormula sqrt() { return new SquareRoot(this); }

    default SpellFormula plus(SpellFormula other) { return Sum.of(this, other, false); }

    default SpellFormula plus(double value) { return plus(constant(value)); }

    default SpellFormula minus(SpellFormula other) { return Sum.of(this, other, true); }

    default SpellFormula minus(double value) { return minus(constant(value)); }

    default SpellFormula times(SpellFormula other) { return Product.of(this, other, false); }

    default SpellFormula times(double value) { return times(constant(value)); }

    default SpellFormula div(SpellFormula other) { return Product.of(this, other, true); }

    default SpellFormula div(double value) { return div(constant(value)); }

    /** Value rounded to at most two decimals, trailing zeros removed. */
    static String format(double value) {
        if (!Double.isFinite(value)) return "∞";
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    // ---------------------------------------------------------------- terms

    record SquareRoot(SpellFormula radicand) implements SpellFormula {
        public SquareRoot { Objects.requireNonNull(radicand, "radicand"); }
        public double evaluate(Env env) { return Math.sqrt(Math.max(0, radicand.evaluate(env))); }
        public MutableComponent describe() { return Component.literal("√").append(bracket(radicand)); }
    }

    record Constant(double value) implements SpellFormula {
        public double evaluate(Env env) { return value; }
        public MutableComponent describe() { return Component.literal(format(value)); }
    }

    final class Level implements SpellFormula {
        static final Level INSTANCE = new Level();

        private Level() {}

        public double evaluate(Env env) { return env.level(); }

        public MutableComponent describe() { return Component.translatable("spell.cube_tale_magic_lib.formula.level"); }
    }

    record AttributeValue(Holder<Attribute> attribute) implements SpellFormula {
        public AttributeValue {
            Objects.requireNonNull(attribute, "attribute");
        }

        public double evaluate(Env env) { return env.attribute(attribute); }

        public MutableComponent describe() { return Component.translatable(attribute.value().getDescriptionId()); }
    }

    /** Terms added in order; {@code negated[i]} subtracts term i (never the first). */
    record Sum(List<SpellFormula> terms, List<Boolean> negated) implements SpellFormula {
        public Sum {
            terms = List.copyOf(terms);
            negated = List.copyOf(negated);
        }

        static SpellFormula of(SpellFormula left, SpellFormula right, boolean subtract) {
            List<SpellFormula> terms = new ArrayList<>();
            List<Boolean> negated = new ArrayList<>();
            if (left instanceof Sum sum) {
                terms.addAll(sum.terms);
                negated.addAll(sum.negated);
            } else {
                terms.add(left);
                negated.add(false);
            }
            terms.add(right);
            negated.add(subtract);
            return new Sum(terms, negated);
        }

        public double evaluate(Env env) {
            double total = 0;
            for (int i = 0; i < terms.size(); i++)
                total += negated.get(i) ? -terms.get(i).evaluate(env) : terms.get(i).evaluate(env);
            return total;
        }

        public MutableComponent describe() {
            MutableComponent out = Component.empty();
            for (int i = 0; i < terms.size(); i++) {
                if (i > 0) out.append(negated.get(i) ? " - " : " + ");
                SpellFormula term = terms.get(i);
                // A subtracted sum needs brackets: a - (b + c).
                out.append(negated.get(i) && term instanceof Sum ? bracket(term) : term.describe());
            }
            return out;
        }
    }

    /** Factors multiplied in order; {@code divided[i]} divides by factor i (never the first). */
    record Product(List<SpellFormula> factors, List<Boolean> divided) implements SpellFormula {
        public Product {
            factors = List.copyOf(factors);
            divided = List.copyOf(divided);
        }

        static SpellFormula of(SpellFormula left, SpellFormula right, boolean divide) {
            List<SpellFormula> factors = new ArrayList<>();
            List<Boolean> divided = new ArrayList<>();
            if (left instanceof Product product) {
                factors.addAll(product.factors);
                divided.addAll(product.divided);
            } else {
                factors.add(left);
                divided.add(false);
            }
            factors.add(right);
            divided.add(divide);
            return new Product(factors, divided);
        }

        public double evaluate(Env env) {
            double total = 1;
            for (int i = 0; i < factors.size(); i++) {
                double value = factors.get(i).evaluate(env);
                if (divided.get(i)) total = value == 0 ? 0 : total / value;
                else total *= value;
            }
            return total;
        }

        public MutableComponent describe() {
            MutableComponent out = Component.empty();
            for (int i = 0; i < factors.size(); i++) {
                if (i > 0) out.append(divided.get(i) ? " ÷ " : " × ");
                SpellFormula factor = factors.get(i);
                boolean needsBracket = factor instanceof Sum || (divided.get(i) && factor instanceof Product);
                out.append(needsBracket ? bracket(factor) : factor.describe());
            }
            return out;
        }
    }

    private static MutableComponent bracket(SpellFormula formula) {
        return Component.literal("(").append(formula.describe()).append(")");
    }
}
