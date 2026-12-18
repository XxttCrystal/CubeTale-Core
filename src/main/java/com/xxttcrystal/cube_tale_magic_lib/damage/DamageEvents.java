package com.xxttcrystal.cube_tale_magic_lib.damage;

import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageClassification;
import com.xxttcrystal.cube_tale_magic_lib.combat.CombatPipeline;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Common-side integration; classification overrides do not change type mechanics. */
public final class DamageEvents {
    private DamageEvents() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(DamageEvents::onTagsUpdated);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, DamageEvents::onInvulnerabilityCheck);
        NeoForge.EVENT_BUS.addListener(DamageEvents::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, DamageEvents::onDamagePre);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, CombatPipeline::afterDamage);
    }

    private static void onTagsUpdated(TagsUpdatedEvent event) {
        DamageClassification.validate(event.getRegistryAccess());
        LogUtils.getLogger().info("Damage tree validated against {} damage types ({})",
                event.getRegistryAccess().registryOrThrow(Registries.DAMAGE_TYPE).size(), event.getUpdateCause());
    }

    private static void onInvulnerabilityCheck(EntityInvulnerabilityCheckEvent event) {
        // Vanilla allows a creative attacker to bypass the entity's invulnerable flag.
        // Our true damage must still respect an explicitly invulnerable target.
        if ((event.getEntity() instanceof net.minecraft.world.entity.LivingEntity living
                && living.hasEffect(com.xxttcrystal.cube_tale_magic_lib.effect.Invulnerability.EFFECT))
                || (DamageClassification.usesTrueDamageRules(event.getSource()) && event.getEntity().isInvulnerable())) {
            event.setInvulnerable(true);
        }
    }

    private static void onIncomingDamage(LivingIncomingDamageEvent event) {
        CombatPipeline.incoming(event);
    }

    private static void onDamagePre(LivingDamageEvent.Pre event) {
        if (event.getEntity().level().isClientSide) return;
        float damage = CombatPipeline.resist(event.getEntity(), event.getSource(), event.getNewDamage());
        damage = CombatPipeline.finalMultiplier(event.getEntity(), event.getSource(), damage);
        var hit = new com.xxttcrystal.cube_tale_magic_lib.api.damage.BeforeAbsorptionEvent(event.getEntity(), event.getSource(), damage);
        event.setNewDamage(NeoForge.EVENT_BUS.post(hit).amount());
    }
}
