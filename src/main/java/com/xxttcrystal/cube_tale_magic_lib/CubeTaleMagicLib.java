package com.xxttcrystal.cube_tale_magic_lib;

import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.combat.CombatNetwork;
import com.xxttcrystal.cube_tale_magic_lib.client.damage.DamageNumberClientConfig;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellClientConfig;
import com.xxttcrystal.cube_tale_magic_lib.combat.display.DamageNumberDisplay;
import com.xxttcrystal.cube_tale_magic_lib.config.CombatConfig;
import com.xxttcrystal.cube_tale_magic_lib.damage.DamageEvents;
import com.xxttcrystal.cube_tale_magic_lib.registry.DamageBranches;
import com.xxttcrystal.cube_tale_magic_lib.registry.ElementTypes;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.utility.UtilityEvents;
import com.xxttcrystal.cube_tale_magic_lib.vitality.VitalityAttachments;
import com.xxttcrystal.cube_tale_magic_lib.vitality.VitalityEvents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(CubeTaleMagicLib.MOD_ID)
public final class CubeTaleMagicLib {
    public static final String MOD_ID = "cube_tale_magic_lib";
    private static final Logger LOGGER = LogUtils.getLogger();

    public CubeTaleMagicLib(IEventBus modEventBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, CombatConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, DamageNumberClientConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, SpellClientConfig.SPEC, "cube_tale_magic_lib-spell-client.toml");
        ElementTypes.register(modEventBus);
        DamageBranches.register(modEventBus);
        ModAttributes.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.api.form.PlayerForms.register(modEventBus);
        CombatNetwork.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.combat.CombatRollProtection.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.effect.ShockwaveNetwork.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.effect.ShockShellNetwork.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.effect.GroundFractureEffectNetwork.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.effect.ScreenFlashNetwork.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.api.effect.EntityAsh.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.effect.EffectParticles.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.effect.ExtremeSlowness.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.effect.BleedingEffect.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.effect.ControlImmunity.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.effect.ColdEffects.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.api.effect.PlayerRescue.register();
        com.xxttcrystal.cube_tale_magic_lib.api.effect.ForcedEffects.register();
        com.xxttcrystal.cube_tale_magic_lib.effect.BaneCritical.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.effect.Invulnerability.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.effect.Paralysis.register(modEventBus);
        DamageNumberDisplay.register(modEventBus);
        VitalityAttachments.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.mana.Mana.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.registry.Spells.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.SpellDomains.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.spell.SpellAttachments.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAi.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.spell.SpellNetwork.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.api.animation.PlayerAnimations.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellStudyTriggers.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellStudy.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.spell.cast.CastInput.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.spell.cast.BraceletModeInput.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.StudyNetwork.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.registry.ModItems.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.item.WovenArmor.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.item.Spears.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.item.SpellBookEditing.register(modEventBus);
        com.xxttcrystal.cube_tale_magic_lib.registry.ModBlocks.register(modEventBus);
        UtilityEvents.register(modEventBus);
        VitalityEvents.register();
        DamageEvents.register();
        com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellDamage.registerEvents();
        com.xxttcrystal.cube_tale_magic_lib.spell.SpellEvents.register();
        com.xxttcrystal.cube_tale_magic_lib.item.SpellCoreItem.registerEvents();
        LOGGER.info("Initializing {} {}", container.getModInfo().getDisplayName(),
                container.getModInfo().getVersion());
    }
}
