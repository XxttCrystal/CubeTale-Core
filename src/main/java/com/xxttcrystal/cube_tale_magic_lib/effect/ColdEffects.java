package com.xxttcrystal.cube_tale_magic_lib.effect;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ForcedEffects;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.TimedDebuff;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ColdEffects {
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, CubeTaleMagicLib.MOD_ID);
    public static final DeferredHolder<MobEffect, MobEffect> CHILL = EFFECTS.register("chill", () -> create(false));
    public static final DeferredHolder<MobEffect, MobEffect> FROZEN = EFFECTS.register("frozen", () -> create(true));
    private ColdEffects() {}

    private static MobEffect create(boolean frozen) {
        var id = (frozen ? FROZEN : CHILL).getId();
        var effect = new TimedDebuff(frozen ? 0x3476CA : 0xA7E6F8, frozen ? 0 : 600) {
            @Override public void onEffectStarted(LivingEntity target, int amplifier) {
                if (!frozen || ActionRestrictions.controlImmune(target)) return;
                ActionRestrictions.interrupt(target);
                if (target instanceof ServerPlayer player && player.containerMenu != player.inventoryMenu)
                    player.closeContainer();
            }
        };
        effect.addAttributeModifier(ModAttributes.get("water_damage_resistance"), id, Operation.ADD_VALUE, a -> frozen ? -.3 : -.2);
        effect.addAttributeModifier(ModAttributes.get("physical_damage_resistance"), id, Operation.ADD_VALUE, a -> frozen ? -.15 : -.1);
        effect.addAttributeModifier(ModAttributes.get("dodge_chance"), id,
                frozen ? Operation.ADD_MULTIPLIED_TOTAL : Operation.ADD_VALUE, a -> frozen ? -1 : -.25);
        if (!frozen) effect.addAttributeModifier(Attributes.MOVEMENT_SPEED, id, Operation.ADD_MULTIPLIED_TOTAL, a -> -.2);
        return effect;
    }

    public static boolean frozen(LivingEntity target) {
        return target.hasEffect(FROZEN) && !ActionRestrictions.controlImmune(target);
    }

    // Observers receive the synced modifiers even when they do not get the owner's potion list.
    public static boolean visible(LivingEntity target, ResourceLocation id) {
        var instance = target.getAttribute(ModAttributes.get("water_damage_resistance"));
        return instance != null && instance.getModifier(id) != null;
    }

    public static void register(IEventBus bus) {
        EFFECTS.register(bus);
        ActionRestrictions.register(ColdEffects::frozen, t -> frozen(t) ? 0 : t.hasEffect(CHILL) ? .5 : 1);
        ForcedEffects.registerImmunity((t, e) -> e.getEffect().is(FROZEN) && ActionRestrictions.controlImmune(t));
        NeoForge.EVENT_BUS.addListener((MobEffectEvent.Applicable e) -> {
            if (e.getEffectInstance().getEffect().is(FROZEN) && ActionRestrictions.controlImmune(e.getEntity()))
                e.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        });
    }
}
