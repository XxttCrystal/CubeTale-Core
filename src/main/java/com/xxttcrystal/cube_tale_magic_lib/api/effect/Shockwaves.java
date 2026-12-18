package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import com.xxttcrystal.cube_tale_magic_lib.effect.ShockwaveNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Spawns {@link Shockwave} rings. Called on the server, the wave is sent to players within {@link #VIEW_DISTANCE}
 * blocks; called on the client, it is added locally. The plane of the ring is horizontal unless a normal is given.
 */
public final class Shockwaves {
    public static final double VIEW_DISTANCE = 96;
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private Shockwaves() {}

    public static void spawn(Level level, Vec3 centre, Shockwave wave) { spawn(level, centre, UP, wave); }

    public static void spawn(Level level, Vec3 centre, Vec3 normal, Shockwave wave) {
        if (!(normal.lengthSqr() > 1e-8)) throw new IllegalArgumentException("Shockwave normal must not be zero");
        var payload = new ShockwaveNetwork.Payload(centre, normal.normalize(), wave);
        if (level instanceof ServerLevel server)
            PacketDistributor.sendToPlayersNear(server, null, centre.x, centre.y, centre.z, VIEW_DISTANCE, payload);
        else if (level.isClientSide) ShockwaveNetwork.addClient(payload);
    }
}
