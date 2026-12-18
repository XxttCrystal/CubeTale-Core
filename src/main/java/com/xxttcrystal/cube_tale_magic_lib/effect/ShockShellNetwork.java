package com.xxttcrystal.cube_tale_magic_lib.effect;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ShockShell;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Server-to-client spherical shock-shell spawns; visual only. */
public final class ShockShellNetwork {
    private ShockShellNetwork() {}

    public record Payload(Vec3 centre, ShockShell shell) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "shock_shell"));
        private static final StreamCodec<FriendlyByteBuf, Vec3> VEC = StreamCodec.ofMember(
                (vec, buf) -> buf.writeDouble(vec.x).writeDouble(vec.y).writeDouble(vec.z),
                buf -> new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
        public static final StreamCodec<FriendlyByteBuf, Payload> CODEC = StreamCodec.composite(
                VEC, Payload::centre, ShockShell.STREAM_CODEC, Payload::shell, Payload::new);

        @Override public Type<Payload> type() { return TYPE; }
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").playToClient(Payload.TYPE,
                Payload.CODEC, (payload, context) -> context.enqueueWork(() -> addClient(payload))));
    }

    public static void addClient(Payload payload) {
        com.xxttcrystal.cube_tale_magic_lib.client.effect.ShockShellRenderer.add(payload.centre(), payload.shell());
    }
}
