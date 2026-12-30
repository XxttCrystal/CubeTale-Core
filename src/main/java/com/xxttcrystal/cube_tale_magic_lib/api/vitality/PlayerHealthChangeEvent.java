package com.xxttcrystal.cube_tale_magic_lib.api.vitality;

import net.minecraft.world.damagesource.DamageSource;
import org.jetbrains.annotations.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/** Server-side intervention at the logical health write, after damage reductions or healing scaling. */
public final class PlayerHealthChangeEvent extends Event {
    private final ServerPlayer player;
    private final double proposedHealth;
    private final @Nullable DamageSource source;
    private float replacement = Float.NaN;

    public PlayerHealthChangeEvent(ServerPlayer player, double proposedHealth) {
        this(player, proposedHealth, null);
    }

    public PlayerHealthChangeEvent(ServerPlayer player, double proposedHealth, @Nullable DamageSource source) {
        this.source = source;
        this.player = player;
        this.proposedHealth = proposedHealth;
    }

    /** Absent on direct health writes and heals. */
    public @Nullable DamageSource source() { return source; }
    public ServerPlayer player() { return player; }
    public double proposedHealth() { return proposedHealth; }

    /** Replace the write with positive red health and suppress healing overflow into absorption. */
    public void replaceWith(float health) {
        if (!Float.isFinite(health) || health <= 0) throw new IllegalArgumentException("Expected positive finite health");
        replacement = health;
    }

    float replacement() { return replacement; }
}
