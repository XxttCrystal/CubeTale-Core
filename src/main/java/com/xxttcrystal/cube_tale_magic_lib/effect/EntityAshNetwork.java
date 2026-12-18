package com.xxttcrystal.cube_tale_magic_lib.effect;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Ordered server-to-client model preparation and death outcome. No state is persisted. */
public final class EntityAshNetwork {
    public static final byte PREPARE = 0, COMMIT = 1, CANCEL = 2;

    private EntityAshNetwork() {}

    public record Payload(ResourceLocation dimension, int entityId, UUID entityUuid, long token, byte phase)
            implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "entity_ash"));
        public static final StreamCodec<FriendlyByteBuf, Payload> CODEC = StreamCodec.of((buf, payload) -> {
            buf.writeResourceLocation(payload.dimension);
            buf.writeVarInt(payload.entityId);
            buf.writeUUID(payload.entityUuid);
            buf.writeLong(payload.token);
            buf.writeByte(payload.phase);
        }, buf -> new Payload(buf.readResourceLocation(), buf.readVarInt(), buf.readUUID(), buf.readLong(), buf.readByte()));

        @Override public Type<Payload> type() { return TYPE; }
    }

    public static void send(LivingEntity target, long token, byte phase) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(target,
                new Payload(target.level().dimension().location(), target.getId(), target.getUUID(), token, phase));
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").playToClient(
                Payload.TYPE, Payload.CODEC, (payload, context) -> context.enqueueWork(() ->
                        com.xxttcrystal.cube_tale_magic_lib.client.effect.EntityAshRenderer.receive(payload))));
    }
}
