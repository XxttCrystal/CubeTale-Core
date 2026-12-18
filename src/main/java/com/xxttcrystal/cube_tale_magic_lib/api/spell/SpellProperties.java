package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import com.xxttcrystal.cube_tale_magic_lib.api.element.ElementType;
import java.util.Objects;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;

/**
 * Static spell configuration, fixed at registration. Targeting and indicators live in {@link Spell#targetRule()}.
 *
 * @param mode chant behaviour
 * @param manaCost mana spent at the lowest level at each resolve (for {@link CastMode#CONTINUOUS}, per resolve interval)
 * @param manaCostPerLevel additional mana per level above {@code level}; defaults to zero
 * @param chantTicks chant length at {@code charge_speed = 1}; the full-charge point for {@link CastMode#CHARGE_HOLD}
 *        and the maximum channel duration for {@link CastMode#CONTINUOUS} ({@code 0} = until explicitly stopped)
 * @param warmupTicks optional opening chant for a continuous channel. It is scaled by chant time and charge speed;
 *        zero preserves the original continuous behaviour
 * @param resolveInterval ticks between resolves of a continuous channel
 * @param minCharge charge ratio (0..1) a {@link CastMode#CHARGE_HOLD} release needs to take effect
 * @param cooldownTicks ordinary cooldown, or sequential recovery time per stored charge
 * @param primaryElement display and classification only (icon, colour, grouping); {@code null} for non-elemental or
 *        mixed spells. It has no gameplay effect: damage types and power scaling are chosen by the spell itself.
 * @param interrupt chant interruption and movement-slow policy
 * @param channelInterrupt interruption and movement-slow policy after a continuous channel's warmup. When omitted,
 *        the chant policy is reused
 * @param level lowest level of this spell; a caster without a stored level casts at this level
 * @param maxLevel highest level of this spell, {@code >= level}
 * @param rarity E to S; usually how hard the spell is to obtain. Definition and display only for now
 * @param cues sounds and player animations bound to cast phases, played by the pipeline
 * @param maxCharges maximum stored layers; zero disables stored charges
 * @param castIntervalTicks unscaled minimum interval after spending a layer, independent of its recovery timer
 * @param noBook metadata marker for no-book spells; currently has no effect on books or learning
 */
public record SpellProperties(CastMode mode, double manaCost, double manaCostPerLevel, int chantTicks, int warmupTicks,
                              int resolveInterval, double minCharge, int cooldownTicks, @Nullable ResourceKey<ElementType> primaryElement,
                              SpellInterruptRules interrupt, SpellInterruptRules channelInterrupt, int level, int maxLevel, SpellRarity rarity,
                              SpellCues cues, int maxCharges, int castIntervalTicks, boolean noBook) {
    public SpellProperties {
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(interrupt, "interrupt");
        Objects.requireNonNull(rarity, "rarity");
        Objects.requireNonNull(cues, "cues");
        if (!(manaCost >= 0) || Double.isInfinite(manaCost)) throw new IllegalArgumentException("manaCost");
        if (!(manaCostPerLevel >= 0) || Double.isInfinite(manaCostPerLevel)) throw new IllegalArgumentException("manaCostPerLevel");
        if (chantTicks < 0 || cooldownTicks < 0) throw new IllegalArgumentException("negative ticks");
        if (warmupTicks < 0) throw new IllegalArgumentException("negative warmup ticks");
        if (warmupTicks > 0 && mode != CastMode.CONTINUOUS)
            throw new IllegalArgumentException("warmupTicks requires CONTINUOUS");
        channelInterrupt = channelInterrupt == null ? interrupt : channelInterrupt;
        if (maxCharges < 0 || castIntervalTicks < 0) throw new IllegalArgumentException("negative charge configuration");
        if (mode == CastMode.CONTINUOUS && resolveInterval < 1) throw new IllegalArgumentException("resolveInterval >= 1");
        if ((mode == CastMode.CHANT_RELEASE || mode == CastMode.CHARGE_HOLD) && chantTicks < 1)
            throw new IllegalArgumentException(mode + " needs chantTicks >= 1");
        if (!(minCharge >= 0 && minCharge <= 1)) throw new IllegalArgumentException("minCharge within 0..1");
        if (level < 1 || maxLevel < level) throw new IllegalArgumentException("1 <= level <= maxLevel");
        if (!Double.isFinite(manaCost + manaCostPerLevel * (maxLevel - level)))
            throw new IllegalArgumentException("mana cost at maxLevel must be finite");
    }

    /** Compatibility constructor for spells without stored charges or the no-book marker. */
    public SpellProperties(CastMode mode, double manaCost, double manaCostPerLevel, int chantTicks, int resolveInterval,
                           double minCharge, int cooldownTicks, @Nullable ResourceKey<ElementType> primaryElement,
                           SpellInterruptRules interrupt, int level, int maxLevel, SpellRarity rarity, SpellCues cues) {
        this(mode, manaCost, manaCostPerLevel, chantTicks, 0, resolveInterval, minCharge, cooldownTicks,
                primaryElement, interrupt, null, level, maxLevel, rarity, cues, 0, 0, false);
    }

    /** Compatibility constructor for the original continuous/charge configuration without a separate warmup. */
    public SpellProperties(CastMode mode, double manaCost, double manaCostPerLevel, int chantTicks, int resolveInterval,
                           double minCharge, int cooldownTicks, @Nullable ResourceKey<ElementType> primaryElement,
                           SpellInterruptRules interrupt, int level, int maxLevel, SpellRarity rarity, SpellCues cues,
                           int maxCharges, int castIntervalTicks, boolean noBook) {
        this(mode, manaCost, manaCostPerLevel, chantTicks, 0, resolveInterval, minCharge, cooldownTicks,
                primaryElement, interrupt, interrupt, level, maxLevel, rarity, cues, maxCharges, castIntervalTicks, noBook);
    }

    /** Stored charges are independent of the hold-to-charge casting mode. Zero disables this feature. */
    public boolean hasCharges() { return maxCharges > 0; }

    /** Mana for one resolve at the given level, clamped to the registered level range. */
    public double manaCost(int spellLevel) {
        int bounded = Math.max(level, Math.min(maxLevel, spellLevel));
        return manaCost + manaCostPerLevel * (bounded - level);
    }

    public Optional<ResourceKey<ElementType>> primaryElementKey() { return Optional.ofNullable(primaryElement); }

    public static Builder builder(CastMode mode) { return new Builder(mode); }

    public static final class Builder {
        private final CastMode mode;
        private double manaCost;
        private double manaCostPerLevel;
        private int chantTicks;
        private int warmupTicks;
        private int resolveInterval = 1;
        private double minCharge;
        private int cooldownTicks;
        private ResourceKey<ElementType> primaryElement;
        private SpellInterruptRules interrupt = SpellInterruptRules.DEFAULT;
        private SpellInterruptRules channelInterrupt;
        private int level = 1;
        private int maxLevel = 1;
        private SpellRarity rarity = SpellRarity.E;
        private SpellCues cues = SpellCues.EMPTY;
        private int maxCharges;
        private int castIntervalTicks;
        private boolean noBook;

        private Builder(CastMode mode) { this.mode = mode; }

        public Builder manaCost(double value) { manaCost = value; return this; }
        /** Extra mana per level above the registered lowest level; finite, non-negative, default zero. */
        public Builder manaCostPerLevel(double value) { manaCostPerLevel = value; return this; }
        public Builder chantTicks(int value) { chantTicks = value; return this; }
        /** Optional opening chant before a continuous channel starts; zero keeps legacy behaviour. */
        public Builder warmupTicks(int value) { warmupTicks = value; return this; }
        public Builder resolveInterval(int value) { resolveInterval = value; return this; }
        public Builder minCharge(double value) { minCharge = value; return this; }
        public Builder cooldown(int ticks) { cooldownTicks = ticks; return this; }
        /** Enables a charge pool; cooldown becomes the sequential recovery time per layer. */
        public Builder charges(int maximum, int intervalTicks) {
            if (maximum < 1) throw new IllegalArgumentException("maximum charges >= 1");
            maxCharges = maximum;
            castIntervalTicks = intervalTicks;
            return this;
        }
        /** Metadata only: usually a spell used by entities. No book/learning rules are applied yet. */
        public Builder noBook() { return noBook(true); }
        public Builder noBook(boolean value) { noBook = value; return this; }
        /** Display/classification element only; see {@link SpellProperties#primaryElement()}. */
        public Builder primaryElement(ResourceKey<ElementType> value) { primaryElement = value; return this; }
        public Builder interrupt(SpellInterruptRules value) { interrupt = value; return this; }
        /** Interruption policy while a continuous channel is active after its warmup. */
        public Builder channelInterrupt(SpellInterruptRules value) { channelInterrupt = value; return this; }
        /** Registered level and highest level; see {@link SpellProperties#level()}. */
        public Builder level(int value, int max) { level = value; maxLevel = max; return this; }
        /** Rarity E..S, default E; see {@link SpellProperties#rarity()}. */
        public Builder rarity(SpellRarity value) { rarity = value; return this; }
        /** Sound resource played at a cast phase; several sounds per phase are allowed. */
        public Builder sound(SpellPhase phase, SpellSound sound) { cues = cues.withSound(phase, sound); return this; }
        /** Player animation started at a cast phase; one per phase. */
        public Builder animation(SpellPhase phase, net.minecraft.resources.ResourceLocation animation) {
            cues = cues.withAnimation(phase, animation);
            return this;
        }
        public Builder cues(SpellCues value) { cues = value; return this; }

        public SpellProperties build() {
            return new SpellProperties(mode, manaCost, manaCostPerLevel, chantTicks, warmupTicks, resolveInterval, minCharge,
                    cooldownTicks, primaryElement, interrupt, channelInterrupt, level, maxLevel, rarity, cues,
                    maxCharges, castIntervalTicks, noBook);
        }
    }
}
