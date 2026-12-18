package com.xxttcrystal.cube_tale_magic_lib.utility;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Binds a reply to the owner's prediction session, independently of server use-start counts. */
public record ChargeSyncRequestPayload(long session, int hand, ResourceLocation item) implements CustomPacketPayload {
    public static final Type<ChargeSyncRequestPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("cube_tale_magic_lib", "charge_sync_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ChargeSyncRequestPayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarLong(payload.session);
                buf.writeByte(payload.hand);
                buf.writeResourceLocation(payload.item);
            },
            buf -> new ChargeSyncRequestPayload(buf.readVarLong(), buf.readUnsignedByte(), buf.readResourceLocation()));

    @Override
    public Type<ChargeSyncRequestPayload> type() { return TYPE; }

    public static void handle(ChargeSyncRequestPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var player = context.player();
            if (!player.isUsingItem() || player.getUseItem().isEmpty()
                    || payload.hand != player.getUsedItemHand().ordinal()
                    || !payload.item.equals(BuiltInRegistries.ITEM.getKey(player.getUseItem().getItem()))) return;
            // The request carries no progress and can never modify authoritative use state.
            ((ChargeState) player).cubeMagic$replyCharge(payload.session);
        });
    }
}
