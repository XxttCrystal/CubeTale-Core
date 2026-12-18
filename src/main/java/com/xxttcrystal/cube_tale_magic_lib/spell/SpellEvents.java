package com.xxttcrystal.cube_tale_magic_lib.spell;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastEndReason;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Wires the pipeline to ticking, damage, death, logout, dimension changes and client resync. */
public final class SpellEvents {
    private SpellEvents() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SpellEvents::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SpellEvents::damaged);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, SpellEvents::died);
        NeoForge.EVENT_BUS.addListener(SpellEvents::loggedOut);
        NeoForge.EVENT_BUS.addListener(SpellEvents::leftLevel);
        NeoForge.EVENT_BUS.addListener(SpellEvents::loggedIn);
        NeoForge.EVENT_BUS.addListener(SpellEvents::respawned);
        NeoForge.EVENT_BUS.addListener(SpellEvents::changedDimension);
        NeoForge.EVENT_BUS.addListener(SpellEvents::startTracking);
    }

    private static void tick(EntityTickEvent.Post event) {
        if (event.getEntity().level().isClientSide || !(event.getEntity() instanceof LivingEntity living)) return;
        SpellCasterData data = SpellAttachments.existing(living);
        if (data != null) SpellPipeline.tick(living, data);
    }

    private static void damaged(LivingDamageEvent.Post event) {
        if (!event.getEntity().level().isClientSide) SpellPipeline.onDamaged(event.getEntity(), event.getNewDamage());
    }

    private static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity().level().isClientSide) return;
        SpellPipeline.cancel(event.getEntity(), CastEndReason.DEATH);
    }

    private static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        // Fires before the player is saved, so chain state written here persists.
        SpellPipeline.cancelForm(event.getEntity(), CastEndReason.LOGOUT);
        SpellPipeline.cancelCharacterChain(event.getEntity(), CastEndReason.LOGOUT);
        SpellCasterData data = SpellAttachments.existing(event.getEntity());
        if (data != null && data.active != null) SpellPipeline.end(data.active, CastEndReason.LOGOUT);
    }

    private static void leftLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof LivingEntity living)) return;
        SpellCasterData data = SpellAttachments.existing(living);
        if (data == null) return;
        Entity.RemovalReason reason = living.getRemovalReason();
        if (reason == Entity.RemovalReason.CHANGED_DIMENSION) SpellPipeline.cancel(living, CastEndReason.DIMENSION_CHANGE);
        else if (reason == Entity.RemovalReason.KILLED) SpellPipeline.cancel(living, CastEndReason.DEATH);
        else if (!(living instanceof net.minecraft.world.entity.player.Player)) SpellPipeline.cancel(living, CastEndReason.UNLOADED);
        else if (data.active != null) SpellPipeline.end(data.active, CastEndReason.UNLOADED);
    }

    private static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) { resync(event.getEntity()); }

    private static void respawned(PlayerEvent.PlayerRespawnEvent event) { resync(event.getEntity()); }

    private static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        SpellPipeline.cancelCharacterChain(event.getEntity(), CastEndReason.DIMENSION_CHANGE);
        resync(event.getEntity());
    }

    private static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof LivingEntity living && event.getEntity() instanceof ServerPlayer viewer) {
            SpellCasterData data = SpellAttachments.existing(living);
            if (data != null && data.active != null) SpellNetwork.sendMarkerTo(viewer, living, data.active);
        }
    }

    private static void resync(net.minecraft.world.entity.player.Player player) {
        if (player instanceof ServerPlayer server) SpellNetwork.sendState(server);
    }
}
