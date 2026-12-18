package com.xxttcrystal.cube_tale_magic_lib.combat;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Complete projectile vectors supplement the vanilla packets' +/-3.9 quantized components. */
public final class CombatNetwork {
    private CombatNetwork() {}
    public static void register(IEventBus modBus) { modBus.addListener(CombatNetwork::registerPayloads); }
    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(ProjectileVelocityPayload.TYPE,
                ProjectileVelocityPayload.CODEC, ProjectileVelocityPayload::handle);
    }
}
