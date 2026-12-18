package com.xxttcrystal.cube_tale_magic_lib.vitality;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Publishes positive vanilla HP before the following attachment packet ends critical protection. */
public record VitalityRecoveryPayload(ResourceLocation dimension, int entityId, UUID uuid, float health)
        implements CustomPacketPayload {
    public static final Type<VitalityRecoveryPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("cube_tale_magic_lib", "vitality_recovery"));
    public static final StreamCodec<RegistryFriendlyByteBuf, VitalityRecoveryPayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeResourceLocation(payload.dimension);
                buf.writeVarInt(payload.entityId);
                buf.writeUUID(payload.uuid);
                buf.writeFloat(payload.health);
            },
            buf -> new VitalityRecoveryPayload(buf.readResourceLocation(), buf.readVarInt(), buf.readUUID(), buf.readFloat()));

    public static VitalityRecoveryPayload of(LivingEntity entity) {
        return new VitalityRecoveryPayload(entity.level().dimension().location(), entity.getId(), entity.getUUID(), entity.getHealth());
    }

    @Override
    public Type<VitalityRecoveryPayload> type() { return TYPE; }

    public static void handle(VitalityRecoveryPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var level = context.player().level();
            var entity = level.getEntity(payload.entityId);
            if (entity instanceof LivingEntity living && entity.getUUID().equals(payload.uuid)
                    && level.dimension().location().equals(payload.dimension)
                    && Float.isFinite(payload.health) && payload.health > 0) {
                ((VitalityAccess) living).ctml$setRawHealth(Math.min(living.getMaxHealth(), payload.health));
            }
        });
    }
}
