package com.xxttcrystal.cube_tale_magic_lib.api.animation;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Keyframed animations for humanoid entities (players and every mob drawn with a humanoid model), played on all
 * clients that track the entity, including the entity's own first-person hands.
 *
 * <p>Animations are client resources at {@code assets/<namespace>/player_animations/<path>.json}; the id is
 * {@code <namespace>:<path>}. The server only sends ids, so data packs never need them. Format and blending rules are
 * in {@code docs/SPELLS.md} and the bundled {@code cast_forward.json}. Use {@link #playTo} to synchronize an
 * animation whose start time is retained by the caller.
 * Spells normally bind animations through {@link com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCues} instead of
 * calling this class.
 */
public final class PlayerAnimations {
    /** Main arm raised straight forward along the view, held briefly, then lowered. First person pushes the hand out. */
    public static final ResourceLocation CAST_FORWARD = id("cast_forward");

    private PlayerAnimations() {}

    public static void register(IEventBus modBus) { modBus.addListener(PlayerAnimations::registerPayloads); }

    /** Starts an animation on the entity, replacing the one it is playing (which fades out). Server side. */
    public static void play(LivingEntity entity, ResourceLocation animation) {
        send(entity, new AnimationPayload(entity.getId(), animation, false));
    }

    /** Fades out the entity's animation if it is {@code animation}; other animations keep playing. Server side. */
    public static void stop(LivingEntity entity, ResourceLocation animation) {
        send(entity, new AnimationPayload(entity.getId(), animation, true));
    }

    public static void playTo(ServerPlayer viewer, LivingEntity entity, ResourceLocation animation, int elapsedTicks) {
        PacketDistributor.sendToPlayer(viewer, new AnimationPayload(entity.getId(), animation, false, Math.max(0, elapsedTicks)));
    }

    private static void send(LivingEntity entity, AnimationPayload payload) {
        Objects.requireNonNull(payload.animation(), "animation");
        if (entity.level().isClientSide) return;
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, payload);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("2").playToClient(AnimationPayload.TYPE, AnimationPayload.CODEC, (payload, context) ->
                context.enqueueWork(() -> com.xxttcrystal.cube_tale_magic_lib.client.animation.ClientAnimations.apply(payload)));
    }

    /** {@code stop = true} fades out the named animation; otherwise starts it. */
    public record AnimationPayload(int entityId, ResourceLocation animation, boolean stop, int elapsedTicks) implements CustomPacketPayload {
        public AnimationPayload(int entityId, ResourceLocation animation, boolean stop) {
            this(entityId, animation, stop, 0);
        }

        public static final Type<AnimationPayload> TYPE = new Type<>(id("player_animation"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AnimationPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, AnimationPayload::entityId, ResourceLocation.STREAM_CODEC, AnimationPayload::animation,
                ByteBufCodecs.BOOL, AnimationPayload::stop, ByteBufCodecs.VAR_INT, AnimationPayload::elapsedTicks,
                AnimationPayload::new);

        public Type<AnimationPayload> type() { return TYPE; }
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path); }
}
