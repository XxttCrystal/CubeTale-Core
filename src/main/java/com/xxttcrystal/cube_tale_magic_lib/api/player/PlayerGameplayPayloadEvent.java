package com.xxttcrystal.cube_tale_magic_lib.api.player;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class PlayerGameplayPayloadEvent extends Event implements ICancellableEvent {
    private final ServerPlayer player;
    private final ResourceLocation type;

    private PlayerGameplayPayloadEvent(ServerPlayer player, ResourceLocation type) {
        this.player = player;
        this.type = type;
    }

    public ServerPlayer player() { return player; }
    public ResourceLocation type() { return type; }

    public static boolean allows(ServerPlayer player, CustomPacketPayload payload) {
        return !NeoForge.EVENT_BUS.post(new PlayerGameplayPayloadEvent(player, payload.type().id())).isCanceled();
    }
}
