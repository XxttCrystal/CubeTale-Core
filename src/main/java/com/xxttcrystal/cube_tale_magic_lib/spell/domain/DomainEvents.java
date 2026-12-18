package com.xxttcrystal.cube_tale_magic_lib.spell.domain;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ChunkTicketLevelUpdatedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Server-only lifecycle wiring; no domain entity or forced chunk tickets are created. */
public final class DomainEvents {
    private DomainEvents() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(DomainEvents::tick);
        NeoForge.EVENT_BUS.addListener(DomainEvents::chunkLoaded);
        NeoForge.EVENT_BUS.addListener(DomainEvents::chunkUnloaded);
        NeoForge.EVENT_BUS.addListener(DomainEvents::chunkTicketChanged);
        NeoForge.EVENT_BUS.addListener(DomainEvents::watch);
        NeoForge.EVENT_BUS.addListener(DomainEvents::unwatch);
        NeoForge.EVENT_BUS.addListener(DomainEvents::join);
        NeoForge.EVENT_BUS.addListener(DomainEvents::leave);
        NeoForge.EVENT_BUS.addListener(DomainEvents::logout);
    }

    private static void tick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) DomainSavedData.get(level).tick(level);
    }
    private static void chunkLoaded(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level)
            DomainSavedData.get(level).chunkLoaded(event.getChunk().getPos());
    }
    private static void chunkUnloaded(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level)
            DomainSavedData.get(level).chunkUnloaded(level, event.getChunk().getPos());
    }
    private static void chunkTicketChanged(ChunkTicketLevelUpdatedEvent event) {
        DomainSavedData.get(event.getLevel()).chunkTicketChanged(new ChunkPos(event.getChunkPos()),
                event.getNewTicketLevel() <= ChunkLevel.byStatus(ChunkStatus.FULL));
    }
    private static void watch(ChunkWatchEvent.Sent event) {
        DomainSavedData.get(event.getLevel()).watch(event.getLevel(), event.getPlayer(), event.getPos());
    }
    private static void unwatch(ChunkWatchEvent.UnWatch event) {
        DomainSavedData.get(event.getLevel()).unwatch(event.getLevel(), event.getPlayer(), event.getPos());
    }
    private static void join(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity living)
            DomainSavedData.get(level).joining(living);
    }
    private static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof LivingEntity living)
            DomainSavedData.get(level).leaving(living);
    }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity().level() instanceof ServerLevel level)
            DomainSavedData.get(level).leaving(event.getEntity());
    }
}
