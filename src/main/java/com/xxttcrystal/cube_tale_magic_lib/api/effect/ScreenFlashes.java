package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import com.xxttcrystal.cube_tale_magic_lib.effect.ScreenFlashNetwork;
import java.util.Objects;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/** Sends transient view effects only to the explicitly chosen player; no gameplay or saved data is changed. */
public final class ScreenFlashes {
    private ScreenFlashes() {}

    public static void send(ServerPlayer player) { send(player, ScreenFlash.DEFAULT); }

    public static void send(ServerPlayer player, ScreenFlash flash) {
        PacketDistributor.sendToPlayer(Objects.requireNonNull(player),
                new ScreenFlashNetwork.Payload(Objects.requireNonNull(flash)));
    }
}
