package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import com.xxttcrystal.cube_tale_magic_lib.effect.GroundFractureEffectNetwork;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.GroundFracture;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** Spawns temporary terrain-textured ground fractures for visual-only impacts. */
public final class GroundFractureEffects {
    public static final double VIEW_DISTANCE = 96;
    public static final int MAX_PATHS = 12, MAX_DURATION = 1200;

    private GroundFractureEffects() {}

    public static void spawn(Level level, Vec3 centre, List<GroundFracture> paths, int seed, int duration) {
        if (paths.isEmpty() || paths.size() > MAX_PATHS || duration < 1 || duration > MAX_DURATION)
            throw new IllegalArgumentException("Invalid ground-fracture effect");
        var payload = new GroundFractureEffectNetwork.Payload(centre, List.copyOf(paths), seed, duration);
        if (level instanceof ServerLevel server)
            PacketDistributor.sendToPlayersNear(server, null, centre.x, centre.y, centre.z, VIEW_DISTANCE, payload);
        else if (level.isClientSide) GroundFractureEffectNetwork.addClient(payload);
    }
}
