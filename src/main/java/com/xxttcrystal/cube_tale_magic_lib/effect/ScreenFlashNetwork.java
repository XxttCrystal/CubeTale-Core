package com.xxttcrystal.cube_tale_magic_lib.effect;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ScreenFlash;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Server-selected recipients; client-only rendering is dispatched after network handling. */
public final class ScreenFlashNetwork {
    private ScreenFlashNetwork() {}

    public record Payload(ScreenFlash flash) implements CustomPacketPayload {
        public static final Type<Payload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "screen_flash"));
        public static final StreamCodec<FriendlyByteBuf, Payload> CODEC =
                StreamCodec.composite(ScreenFlash.STREAM_CODEC, Payload::flash, Payload::new);

        @Override
        public Type<Payload> type() { return TYPE; }
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").playToClient(Payload.TYPE,
                Payload.CODEC, (payload, context) -> context.enqueueWork(() -> addClient(payload))));
    }

    /** Client thread only. */
    public static void addClient(Payload payload) {
        com.xxttcrystal.cube_tale_magic_lib.client.effect.ScreenFlashRenderer.add(payload.flash());
    }
}
