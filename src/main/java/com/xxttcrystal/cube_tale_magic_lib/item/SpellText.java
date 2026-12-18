package com.xxttcrystal.cube_tale_magic_lib.item;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellInterruptRules;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellFormula;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellProperties;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetingSpec;
import com.xxttcrystal.cube_tale_magic_lib.registry.ElementTypes;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.LivingEntity;

/**
 * Text shown for a spell in the codex and in tooltips. Values are either the registered ones or, with a viewer,
 * the actual values after the viewer's mana cost / chant time / cooldown multipliers.
 */
public final class SpellText {
    private static final String P = "spell.cube_tale_magic_lib.";

    private SpellText() {}

    /** Multipliers applied to the displayed values: all 1 for the registered values. {@code viewer} is null then. */
    public record Scale(double mana, double chant, double cooldown, @Nullable LivingEntity viewer) {
        public static final Scale REGISTERED = new Scale(1, 1, 1, null);

        public static Scale of(@Nullable LivingEntity viewer) {
            if (viewer == null) return REGISTERED;
            return new Scale(SpellPipeline.multiplier(viewer, "mana_cost_multiplier"),
                    SpellPipeline.multiplier(viewer, "chant_time_multiplier"),
                    SpellPipeline.multiplier(viewer, "cooldown_multiplier"), viewer);
        }

        /** Multipliers without a viewer (tests and previews). */
        public Scale(double mana, double chant, double cooldown) { this(mana, chant, cooldown, null); }

        public boolean isIdentity() { return mana == 1 && chant == 1 && cooldown == 1; }
    }

    public static MutableComponent element(Spell spell) {
        return spell.properties().primaryElementKey()
                .flatMap(key -> Optional.ofNullable(ElementTypes.REGISTRY.get(key)))
                .map(type -> type.displayName())
                .orElseGet(() -> Component.translatable(P + "element.none"));
    }

    /** Lowest level / highest level. */
    public static MutableComponent level(Spell spell) {
        return level(spell, spell.properties().level());
    }

    public static MutableComponent level(Spell spell, int level) {
        return Component.literal(roman(level) + " / " + roman(spell.properties().maxLevel()));
    }

    /** A viewer's level / highest level; the lowest level without a viewer. */
    public static MutableComponent level(Spell spell, @Nullable LivingEntity viewer) {
        int level = viewer == null ? spell.properties().level()
                : com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster.level(viewer, spell);
        return Component.literal(roman(level) + " / " + roman(spell.properties().maxLevel()));
    }

    public static MutableComponent mode(Spell spell) {
        return Component.translatable(P + "mode." + spell.properties().mode().name().toLowerCase(java.util.Locale.ROOT));
    }

    public static MutableComponent mana(Spell spell, Scale scale) {
        return mana(spell, scale, scale.viewer() == null ? spell.properties().level()
                : com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster.level(scale.viewer(), spell));
    }

    /** Mana at the specified spell or item level, with the displayed viewer's multiplier. */
    public static MutableComponent mana(Spell spell, Scale scale, int level) {
        SpellProperties props = spell.properties();
        String value = number(props.manaCost(level) * scale.mana());
        if (props.mode() == CastMode.CONTINUOUS)
            return Component.translatable(P + "mana.per_pulse", value, seconds(props.resolveInterval()));
        return Component.literal(value);
    }

    /** Chant time or channel duration; a channel with a warmup shows both phases separately. */
    public static MutableComponent chant(Spell spell, Scale scale) {
        SpellProperties props = spell.properties();
        if (props.mode() == CastMode.CONTINUOUS && props.warmupTicks() > 0) {
            // Only the opening chant is scaled; the following channel lasts a fixed number of real ticks.
            double warmup = props.warmupTicks() * scale.chant();
            MutableComponent channel = props.chantTicks() <= 0 ? Component.translatable(P + "chant.until_release")
                    : Component.translatable(P + "seconds", seconds(props.chantTicks()));
            return warmup <= 0 ? Component.translatable(P + "chant.instant_then_channel", channel)
                    : Component.translatable(P + "chant.then_channel",
                            Component.translatable(P + "seconds", seconds(warmup)), channel);
        }
        double ticks = props.chantTicks() * scale.chant();
        return switch (props.mode()) {
            case INSTANT -> Component.translatable(P + "chant.instant");
            case CHANT_RELEASE, CHARGE_HOLD -> ticks <= 0 ? Component.translatable(P + "chant.instant")
                    : Component.translatable(P + "seconds", seconds(ticks));
            case CONTINUOUS -> props.chantTicks() <= 0 ? Component.translatable(P + "chant.until_release")
                    : Component.translatable(P + "seconds", seconds(ticks));
        };
    }

    public static MutableComponent cooldown(Spell spell, Scale scale) {
        int ticks = SpellPipeline.scaledTicks(spell.properties().cooldownTicks(), scale.cooldown());
        if (spell.properties().hasCharges()) return Component.translatable(P + "charge.per_layer", seconds(ticks));
        return ticks <= 0 ? Component.translatable(P + "cooldown.none") : Component.translatable(P + "seconds", seconds(ticks));
    }

    /** Capacity and the fixed interval between uses; recharge itself uses the cooldown multiplier. */
    public static MutableComponent charges(Spell spell) {
        return Component.translatable(P + "charge.details", spell.properties().maxCharges(),
                seconds(spell.properties().castIntervalTicks()));
    }

    /** Interrupt rule tags, e.g. "受伤 · 移动 · 减速 50%"; "无" when nothing interrupts or slows. */
    public static MutableComponent interrupt(Spell spell) {
        SpellProperties props = spell.properties();
        if (props.mode() == CastMode.CONTINUOUS && props.warmupTicks() > 0)
            return Component.translatable(P + "interrupt.phases", interrupt(props.interrupt(), true),
                    interrupt(props.channelInterrupt(), true));
        SpellInterruptRules rules = props.mode() == CastMode.CONTINUOUS ? props.channelInterrupt() : props.interrupt();
        return interrupt(rules, props.mode() != CastMode.INSTANT);
    }

    private static MutableComponent interrupt(SpellInterruptRules rules, boolean showSlow) {
        List<Component> tags = new ArrayList<>();
        if (rules.interruptOnDamage()) tags.add(Component.translatable(P + "interrupt.damage"));
        if (rules.interruptOnMove()) tags.add(Component.translatable(P + "interrupt.move"));
        if (showSlow && rules.movementSlow() > 0)
            tags.add(Component.translatable(P + "interrupt.slow", Math.round(rules.movementSlow() * 100)));
        if (tags.isEmpty()) return Component.translatable(P + "interrupt.none");
        MutableComponent result = Component.empty();
        for (int i = 0; i < tags.size(); i++) {
            if (i > 0) result.append(" · ");
            result.append(tags.get(i));
        }
        return result;
    }

    public static MutableComponent target(Spell spell) {
        TargetingSpec spec = spell.targetRule().targeting();
        MutableComponent kind = Component.translatable(P + "target." + spec.kind().name().toLowerCase(java.util.Locale.ROOT));
        if (spec.kind() == SpellTarget.Kind.NONE || spec.kind() == SpellTarget.Kind.SELF) return kind;
        return Component.translatable(P + "target.ranged", kind, number(spec.range()));
    }

    /** How description values are shown: registered values, a viewer's actual values, or the formulas. */
    public enum Values { REGISTERED, ACTUAL, FORMULA }

    /** Registered values: attribute defaults and the lowest level. */
    public static Optional<MutableComponent> description(Spell spell) { return description(spell, Values.REGISTERED, null); }

    /**
     * Detailed description from {@code <spell key>.desc} with {@link Spell#descriptionValues()} filled in; empty when
     * the language has no entry. Values are highlighted so they stand out from the text.
     */
    public static Optional<MutableComponent> description(Spell spell, Values mode, @Nullable LivingEntity viewer) {
        return description(spell, mode, viewer, mode == Values.ACTUAL && viewer != null
                ? com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster.level(viewer, spell) : spell.properties().level());
    }

    public static Optional<MutableComponent> description(Spell spell, Values mode, @Nullable LivingEntity viewer, int level) {
        String key = spell.translationKey() + ".desc";
        if (!Language.getInstance().has(key)) return Optional.empty();
        var formulas = spell.descriptionValues();
        SpellFormula.Env env = mode == Values.ACTUAL ? SpellFormula.Env.of(viewer, spell, level) : SpellFormula.Env.registered(spell, level);
        Object[] args = new Object[formulas.size()];
        for (int i = 0; i < args.length; i++) {
            SpellFormula formula = formulas.get(i);
            MutableComponent value = mode == Values.FORMULA
                    ? Component.literal("<").append(formula.describe()).append(">")
                    : Component.literal(SpellFormula.format(formula.evaluate(env)));
            args[i] = value.withStyle(VALUE_STYLE);
        }
        return Optional.of(Component.translatable(key, args));
    }

    /** Highlight for description values: the codex ink accent, readable on parchment and in dark tooltips. */
    private static final net.minecraft.network.chat.Style VALUE_STYLE = net.minecraft.network.chat.Style.EMPTY
            .withColor(net.minecraft.network.chat.TextColor.fromRgb(0x7A5CFF));

    /** Flavour quote from {@code <spell key>.lore}. */
    public static Optional<MutableComponent> lore(Spell spell) { return optional(spell.translationKey() + ".lore"); }

    private static Optional<MutableComponent> optional(String key) {
        return Language.getInstance().has(key) ? Optional.of(Component.translatable(key)) : Optional.empty();
    }

    /** Up to two decimals preserves one-tick precision, including 15 ticks = 0.75 seconds. */
    public static String seconds(double ticks) { return number(ticks / 20.0, 2); }

    /** At most one decimal, trailing zero removed. */
    public static String number(double value) { return number(value, 1); }

    private static String number(double value, int decimals) {
        if (!Double.isFinite(value)) return "∞";
        return BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    public static String roman(int value) {
        if (value <= 0 || value >= 4000) return Integer.toString(value);
        int[] numbers = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] symbols = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < numbers.length; i++) {
            while (value >= numbers[i]) {
                out.append(symbols[i]);
                value -= numbers[i];
            }
        }
        return out.toString();
    }
}
