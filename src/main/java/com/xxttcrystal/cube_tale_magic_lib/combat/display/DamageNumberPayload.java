package com.xxttcrystal.cube_tale_magic_lib.combat.display;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Immutable one-hit notification. Classification is resolved on the server, including explicit overrides. */
public record DamageNumberPayload(ResourceLocation dimension, int entityId, UUID uuid, Vec3 position,
        float amount, DamageNumberStyle style, boolean infinity) implements CustomPacketPayload {
    public static final Type<DamageNumberPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("cube_tale_magic_lib", "damage_number"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DamageNumberPayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeResourceLocation(payload.dimension);
                buf.writeVarInt(payload.entityId);
                buf.writeUUID(payload.uuid);
                buf.writeDouble(payload.position.x);
                buf.writeDouble(payload.position.y);
                buf.writeDouble(payload.position.z);
                buf.writeFloat(payload.amount);
                buf.writeEnum(payload.style);
                buf.writeBoolean(payload.infinity);
            },
            buf -> new DamageNumberPayload(buf.readResourceLocation(), buf.readVarInt(), buf.readUUID(),
                    new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readFloat(),
                    buf.readEnum(DamageNumberStyle.class), buf.readBoolean()));

    public DamageNumberPayload {
        Objects.requireNonNull(dimension, "dimension");
        Objects.requireNonNull(uuid, "uuid");
        Objects.requireNonNull(position, "position");
        Objects.requireNonNull(style, "style");
        if (!Float.isFinite(amount) || amount <= 0)
            throw new IllegalArgumentException("Damage numbers require finite positive damage");
        if (!Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z))
            throw new IllegalArgumentException("Damage number position must be finite");
    }

    @Override public Type<DamageNumberPayload> type() { return TYPE; }

    public static void handle(DamageNumberPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> DamageNumberDisplay.deliverToClient(payload));
    }
}
