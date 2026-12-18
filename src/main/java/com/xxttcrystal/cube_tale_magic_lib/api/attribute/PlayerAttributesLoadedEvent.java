package com.xxttcrystal.cube_tale_magic_lib.api.attribute;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/** Posted before health is applied, after loading attributes from disk or copying base values on respawn. */
public final class PlayerAttributesLoadedEvent extends Event {
    private final ServerPlayer player;
    private final ServerPlayer source;
    private final boolean death;

    public PlayerAttributesLoadedEvent(ServerPlayer player) { this(player, player, false); }

    public PlayerAttributesLoadedEvent(ServerPlayer player, ServerPlayer source, boolean death) {
        this.player = player;
        this.source = source;
        this.death = death;
    }

    public ServerPlayer player() { return player; }
    public ServerPlayer source() { return source; }
    public boolean isDeath() { return death; }
}
