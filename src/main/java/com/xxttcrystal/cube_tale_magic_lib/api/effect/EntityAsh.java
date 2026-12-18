package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import com.xxttcrystal.cube_tale_magic_lib.effect.EntityAshNetwork;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;

/**
 * Two-phase, visual-only replacement of a killed entity with its frozen, blackening, dissolving model.
 * Call prepare immediately before damage, then commit only after an actual, uncancelled death, or cancel.
 * Tokens and client geometry are transient; this API never changes health, death, loot or entity lifetime.
 */
public final class EntityAsh {
    private static final AtomicLong TOKENS = new AtomicLong();

    private EntityAsh() {}

    public static void register(IEventBus modBus) { EntityAshNetwork.register(modBus); }

    /** Sends the pre-hit model capture before vanilla damage/death packets. Zero means no preparation. */
    public static long prepare(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel) || !target.isAlive()) return 0;
        long token = TOKENS.incrementAndGet();
        EntityAshNetwork.send(target, token, EntityAshNetwork.PREPARE);
        return token;
    }

    /** Only call for a death that actually succeeded, after totems and cancellable death events. */
    public static void commit(LivingEntity target, long token) {
        if (token != 0 && target.level() instanceof ServerLevel)
            EntityAshNetwork.send(target, token, EntityAshNetwork.COMMIT);
    }

    /** Releases a preparation when damage missed, was survived, or death was prevented. */
    public static void cancel(LivingEntity target, long token) {
        if (token != 0 && target.level() instanceof ServerLevel)
            EntityAshNetwork.send(target, token, EntityAshNetwork.CANCEL);
    }
}
