package com.xxttcrystal.cube_tale_magic_lib.effect;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.OffensiveSnapshot;
import com.xxttcrystal.cube_tale_magic_lib.config.CombatConfig;
import com.xxttcrystal.cube_tale_magic_lib.mixin.effect.MobEffectDurationAccess;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class BaneCritical {
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, CubeTaleMagicLib.MOD_ID);
    public static final DeferredHolder<MobEffect, MobEffect> DISMEMBERMENT = EFFECTS.register("dismemberment", () ->
            new MobEffect(MobEffectCategory.HARMFUL, 0x9A614E) {}.addAttributeModifier(
                    ModAttributes.get("physical_damage_resistance"), ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "dismemberment"),
                    AttributeModifier.Operation.ADD_VALUE, amplifier -> -(10 + 2 * amplifier) / 100.0));

    private BaneCritical() {}
    public static void register(IEventBus bus) { EFFECTS.register(bus); }

    public static void apply(LivingEntity target, LivingEntity attacker, ItemStack weapon, OffensiveSnapshot offense) {
        if (weapon.isEmpty() || !CombatConfig.baneEnabled()) return;
        var enchantment = target.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolder(Enchantments.BANE_OF_ARTHROPODS);
        int rank = enchantment.map(weapon::getEnchantmentLevel).orElse(0);
        if (rank < 1) return;
        if (CombatConfig.baneSlowness()) target.addEffect(new MobEffectInstance(ExtremeSlowness.EFFECT, 20 * (1 + rank)), attacker);
        if (CombatConfig.baneBleeding()) BleedingEffect.apply(target, attacker, offense, 60 * rank);
        if (CombatConfig.baneDismemberment()) {
            target.addEffect(new MobEffectInstance(DISMEMBERMENT, 240, rank - 1), attacker);
            pruneCoveredTimers(target.getEffect(DISMEMBERMENT));
        }
    }

    private static void pruneCoveredTimers(MobEffectInstance active) {
        while (active != null) {
            var access = (MobEffectDurationAccess) active;
            var hidden = access.cubeMagic$getHiddenEffect();
            while (hidden != null && (active.isInfiniteDuration() || !hidden.isInfiniteDuration() && hidden.getDuration() <= active.getDuration()))
                hidden = ((MobEffectDurationAccess) hidden).cubeMagic$getHiddenEffect();
            access.cubeMagic$setHiddenEffect(hidden);
            active = hidden;
        }
    }
}
