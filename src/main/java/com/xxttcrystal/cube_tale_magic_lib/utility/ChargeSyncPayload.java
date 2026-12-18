package com.xxttcrystal.cube_tale_magic_lib.utility;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Authoritative owner-only corrections. An old use session cannot change a later use. */
public record ChargeSyncPayload(long session, int hand, ResourceLocation item, int remaining, double fraction)
        implements CustomPacketPayload {
    public static final Type<ChargeSyncPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("cube_tale_magic_lib", "charge_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ChargeSyncPayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarLong(payload.session);
                buf.writeByte(payload.hand);
                buf.writeResourceLocation(payload.item);
                buf.writeVarInt(payload.remaining);
                buf.writeDouble(payload.fraction);
            },
            buf -> new ChargeSyncPayload(buf.readVarLong(), buf.readUnsignedByte(),
                    buf.readResourceLocation(), buf.readVarInt(), buf.readDouble()));

    @Override
    public Type<ChargeSyncPayload> type() { return TYPE; }

    public static void handle(ChargeSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ((ChargeState) context.player()).cubeMagic$correctCharge(
                payload.session, payload.hand, payload.item, payload.remaining, payload.fraction));
    }
}
