package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.SpellAiProfile;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.SpellAiProfile.Behavior;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.SpellAiProfile.Category;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.SpellAiProfile.TargetSelector;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/** Java templates for the seven standard behaviors. All defaults can be overridden before build(). */
public final class SpellAiBehaviors {
    private SpellAiBehaviors() {}

    public static Builder attack(ResourceLocation id, ResourceLocation spell) {
        return new Builder(id, spell, Category.ATTACK, TargetSelector.CURRENT_TARGET);
    }
    public static Builder selfHeal(ResourceLocation id, ResourceLocation spell) {
        return new Builder(id, spell, Category.SELF_HEAL, TargetSelector.SELF)
                .condition(injured(SpellAiConditions.Subject.SELF));
    }
    public static Builder buff(ResourceLocation id, ResourceLocation spell) {
        return new Builder(id, spell, Category.BUFF, TargetSelector.SELF);
    }
    public static Builder allyHeal(ResourceLocation id, ResourceLocation spell) {
        return new Builder(id, spell, Category.ALLY_HEAL, TargetSelector.LOWEST_HEALTH_ALLY)
                .condition(new SpellAiConditions.All(List.of(new SpellAiConditions.Ally(true), injured(SpellAiConditions.Subject.TARGET))));
    }
    public static Builder defense(ResourceLocation id, ResourceLocation spell) {
        return new Builder(id, spell, Category.DEFENSE, TargetSelector.SELF)
                .condition(new SpellAiConditions.Any(List.of(recent("hurt"), recent("projectile_threat"))));
    }
    public static Builder rapidMovement(ResourceLocation id, ResourceLocation spell) {
        return new Builder(id, spell, Category.RAPID_MOVEMENT, TargetSelector.APPROACH_POSITION);
    }
    public static Builder dodge(ResourceLocation id, ResourceLocation spell) {
        return new Builder(id, spell, Category.DODGE, TargetSelector.SAFE_DODGE_POSITION)
                .condition(recent("projectile_threat"));
    }

    public static Builder action(ResourceLocation id, SpellAiAction action) {
        return new Builder(id, Category.ATTACK, TargetSelector.CURRENT_TARGET).action(action);
    }

    private static SpellAiCondition injured(SpellAiConditions.Subject subject) {
        return new SpellAiConditions.Health(subject, -Double.MAX_VALUE, Math.nextDown(1.0), true);
    }
    private static SpellAiCondition recent(String path) {
        return new SpellAiConditions.RecentEvent(ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path), 40, Optional.empty());
    }

    public static final class Builder {
        private final ResourceLocation id;
        private final Category category;
        private ResourceLocation spell;
        private ResourceLocation chain;
        private SpellAiAction action;
        private SpellAiProfile.CastMovement castMovement;
        private int level = 1;
        private TargetSelector target;
        private SpellAiCondition condition = new SpellAiConditions.Always(true);
        private int priority;
        private double weight = 1;
        private double releaseCharge = 1;
        private int channelTicks = 40;
        private double minDistance;
        private double maxDistance = 16;
        private boolean interruptible;
        private boolean canInterrupt;
        private Optional<Integer> recastTicks = Optional.empty();

        private Builder(ResourceLocation id, ResourceLocation spell, Category category, TargetSelector target) {
            this(id, category, target);
            this.spell = Objects.requireNonNull(spell);
        }
        private Builder(ResourceLocation id, Category category, TargetSelector target) {
            this.id = Objects.requireNonNull(id);
            this.category = category;
            this.target = target;
            castMovement = category == Category.RAPID_MOVEMENT || category == Category.DODGE
                    ? SpellAiProfile.CastMovement.SPELL_CONTROLLED : SpellAiProfile.CastMovement.AUTO;
        }
        public Builder spell(ResourceLocation value) { spell = Objects.requireNonNull(value); chain = null; action = null; return this; }
        /** Use this template to cast a registered chain instead of a single spell. */
        public Builder chain(ResourceLocation value) { chain = Objects.requireNonNull(value); spell = null; action = null; return this; }
        public Builder action(SpellAiAction value) { action = Objects.requireNonNull(value); spell = null; chain = null; return this; }
        public Builder castMovement(SpellAiProfile.CastMovement value) { castMovement = Objects.requireNonNull(value); return this; }
        public Builder level(int value) { level = value; return this; }
        public Builder target(TargetSelector value) { target = Objects.requireNonNull(value); return this; }
        public Builder condition(SpellAiCondition value) { condition = Objects.requireNonNull(value); return this; }
        public Builder priority(int value) { priority = value; return this; }
        public Builder weight(double value) { weight = value; return this; }
        public Builder releaseCharge(double value) { releaseCharge = value; return this; }
        public Builder channelTicks(int value) { channelTicks = value; return this; }
        public Builder distance(double min, double max) { minDistance = min; maxDistance = max; return this; }
        public Builder interruptible(boolean value) { interruptible = value; return this; }
        public Builder canInterrupt(boolean value) { canInterrupt = value; return this; }
        public Builder recastTicks(int value) { recastTicks = Optional.of(value); return this; }
        public Behavior build() {
            return new Behavior(id, category, Optional.ofNullable(spell), Optional.ofNullable(chain), level,
                    target, condition, priority, weight, releaseCharge, channelTicks, minDistance, maxDistance,
                    interruptible, canInterrupt, recastTicks, Optional.ofNullable(action), castMovement);
        }
    }
}
