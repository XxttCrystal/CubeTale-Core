package com.xxttcrystal.cube_tale_magic_lib.effect;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.Shockwave;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Server-to-client shockwave spawns; visual only. */
public final class ShockwaveNetwork {
    private ShockwaveNetwork() {}

    public record Payload(Vec3 centre, Vec3 normal, Shockwave wave) implements CustomPacketPayload {
        public static final Type<Payload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "shockwave"));
        private static final StreamCodec<FriendlyByteBuf, Vec3> VEC = StreamCodec.ofMember(
                (vec, buf) -> buf.writeDouble(vec.x).writeDouble(vec.y).writeDouble(vec.z),
                buf -> new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
        public static final StreamCodec<FriendlyByteBuf, Payload> CODEC = StreamCodec.composite(
                VEC, Payload::centre, VEC, Payload::normal, Shockwave.STREAM_CODEC, Payload::wave, Payload::new);

        @Override
        public Type<Payload> type() { return TYPE; }
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").playToClient(Payload.TYPE,
                Payload.CODEC, (payload, context) -> context.enqueueWork(() -> addClient(payload))));
    }

    /** Client side only. */
    public static void addClient(Payload payload) {
        com.xxttcrystal.cube_tale_magic_lib.client.effect.ShockwaveRenderer.add(payload.centre(), payload.normal(), payload.wave());
    }
}
