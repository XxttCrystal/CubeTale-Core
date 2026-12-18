package com.xxttcrystal.cube_tale_magic_lib.vitality;

import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

public final class VitalityEvents {
    private VitalityEvents() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(VitalityEvents::tick);
        NeoForge.EVENT_BUS.addListener(VitalityEvents::clonePlayer);
    }

    private static void tick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof LivingEntity entity) Vitality.validateCapacity(entity);
    }

    private static void clonePlayer(PlayerEvent.Clone event) {
        if (event.isWasDeath()) event.getEntity().setData(VitalityAttachments.STATE, VitalityState.EMPTY);
        else {
            event.getEntity().setData(VitalityAttachments.STATE, event.getOriginal().getData(VitalityAttachments.STATE));
            ((VitalityAccess) event.getEntity()).ctml$setRawAbsorption(event.getOriginal().getAbsorptionAmount());
        }
    }

    /** Called after the cancellable death event actually permits a death, including explicit die() calls. */
    public static void clearForDeath(LivingEntity entity) {
        if (!entity.level().isClientSide) entity.setData(VitalityAttachments.STATE, VitalityState.EMPTY);
        ((VitalityAccess) entity).ctml$setRawHealth(0);
    }

    /** The source-aware death hook, shared by ordinary entities and ServerPlayer's override. */
    public static void clearForDeath(LivingEntity entity, DamageSource source) {
        clearForDeath(entity);
        if (!entity.level().isClientSide) NeoForge.EVENT_BUS.post(
                new com.xxttcrystal.cube_tale_magic_lib.api.damage.LivingDeathConfirmedEvent(entity, source));
    }
}
