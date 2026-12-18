package com.xxttcrystal.cube_tale_magic_lib.utility;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class UtilityEvents {
    private UtilityEvents() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(UtilityEvents::registerPayloads);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(ChargeSyncPayload.TYPE, ChargeSyncPayload.CODEC, ChargeSyncPayload::handle);
        event.registrar("1").playToServer(ChargeSyncRequestPayload.TYPE, ChargeSyncRequestPayload.CODEC,
                ChargeSyncRequestPayload::handle);
    }
}
