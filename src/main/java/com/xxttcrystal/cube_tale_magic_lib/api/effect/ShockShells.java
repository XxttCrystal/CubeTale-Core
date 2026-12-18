package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import com.xxttcrystal.cube_tale_magic_lib.effect.ShockShellNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** Spawns visual-only luminous spherical shells on the server or locally on the client. */
public final class ShockShells {
    public static final double VIEW_DISTANCE = 96;

    private ShockShells() {}

    public static void spawn(Level level, Vec3 centre, ShockShell shell) {
        var payload = new ShockShellNetwork.Payload(centre, shell);
        if (level instanceof ServerLevel server)
            PacketDistributor.sendToPlayersNear(server, null, centre.x, centre.y, centre.z, VIEW_DISTANCE, payload);
        else if (level.isClientSide) ShockShellNetwork.addClient(payload);
    }
}
