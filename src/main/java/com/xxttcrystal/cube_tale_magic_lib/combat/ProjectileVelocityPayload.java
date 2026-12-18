package com.xxttcrystal.cube_tale_magic_lib.combat;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The UUID and dimension prevent a stale packet changing a reused entity ID. */
public record ProjectileVelocityPayload(ResourceLocation dimension, int entityId, UUID uuid, Vec3 velocity)
        implements CustomPacketPayload {
    public static final Type<ProjectileVelocityPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("cube_tale_magic_lib", "projectile_velocity"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ProjectileVelocityPayload> CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeResourceLocation(payload.dimension);
                buf.writeVarInt(payload.entityId);
                buf.writeUUID(payload.uuid);
                buf.writeDouble(payload.velocity.x);
                buf.writeDouble(payload.velocity.y);
                buf.writeDouble(payload.velocity.z);
            },
            buf -> new ProjectileVelocityPayload(buf.readResourceLocation(), buf.readVarInt(), buf.readUUID(),
                    new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble())));

    public static ProjectileVelocityPayload of(Projectile projectile) {
        return new ProjectileVelocityPayload(projectile.level().dimension().location(), projectile.getId(),
                projectile.getUUID(), projectile.getDeltaMovement());
    }

    @Override public Type<ProjectileVelocityPayload> type() { return TYPE; }

    public boolean matches(Entity entity) {
        return entity instanceof Projectile && entity.getId() == entityId && entity.getUUID().equals(uuid)
                && entity.level().dimension().location().equals(dimension)
                && Double.isFinite(velocity.x) && Double.isFinite(velocity.y) && Double.isFinite(velocity.z);
    }

    public static void handle(ProjectileVelocityPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var level = context.player().level();
            Entity entity = level.getEntity(payload.entityId);
            if (payload.matches(entity)) {
                entity.setDeltaMovement(payload.velocity);
                ((ProjectileCombatData)entity).cubeMagic$setVelocityApplied(true);
            }
        });
    }
}
