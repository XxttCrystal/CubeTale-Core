package com.xxttcrystal.cube_tale_magic_lib.api.spell.projectile;

import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Emits the projectiles of one resolved spell over server ticks, without casting or charging mana again. */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID)
public final class ProjectileVolley {
    private static final Map<MinecraftServer, List<Volley>> ACTIVE = new IdentityHashMap<>();

    private ProjectileVolley() {}

    private static final class Volley {
        final LivingEntity caster;
        final ServerLevel level;
        final long started;
        final int count, duration;
        final IntFunction<? extends SpellProjectile> factory;
        int next;

        Volley(LivingEntity caster, ServerLevel level, int count, int duration, IntFunction<? extends SpellProjectile> factory) {
            this.caster = caster;
            this.level = level;
            this.started = level.getGameTime();
            this.count = count;
            this.duration = duration;
            this.factory = factory;
        }

        boolean emit() {
            if (caster.isRemoved() || !caster.isAlive() || caster.level() != level) return false;
            long elapsed = level.getGameTime() - started;
            while (next < count && elapsed >= (long) Math.ceil((double) next * duration / Math.max(1, count - 1))) {
                SpellProjectile projectile = factory.apply(next++);
                if (projectile != null) {
                    if (projectile.level() != level) throw new IllegalArgumentException("Volley projectile must belong to the original level");
                    level.addFreshEntity(projectile);
                }
            }
            return next < count;
        }
    }

    /**
     * Emits index 0 immediately, then spreads remaining indices across {@code durationTicks} (last shot included).
     * Call on the server thread with a factory that returns a fully configured, not-yet-added projectile. The factory
     * runs at each actual emission, so it may use the caster's current position. Capture damage/aim before calling;
     * do not retain a mutable cast context. Removal, death or leaving the original level cancels remaining emissions.
     * Pending emissions are transient and do not survive server shutdown.
     */
    public static void fire(LivingEntity caster, int count, int durationTicks, IntFunction<? extends SpellProjectile> factory) {
        if (!(caster.level() instanceof ServerLevel level)) throw new IllegalStateException("Projectile volleys are server-side");
        if (count < 1 || durationTicks < 0) throw new IllegalArgumentException("Invalid volley count or duration");
        Volley volley = new Volley(caster, level, count, durationTicks, factory);
        if (volley.emit()) ACTIVE.computeIfAbsent(level.getServer(), server -> new ArrayList<>()).add(volley);
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        List<Volley> volleys = ACTIVE.remove(event.getServer());
        if (volleys == null) return;
        for (Volley volley : volleys) {
            try {
                if (volley.emit()) ACTIVE.computeIfAbsent(event.getServer(), server -> new ArrayList<>()).add(volley);
            } catch (Exception error) {
                LogUtils.getLogger().error("Stopping failed projectile volley for {}", volley.caster.getUUID(), error);
            }
        }
    }

    @SubscribeEvent
    static void leftLevel(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        List<Volley> volleys = ACTIVE.get(level.getServer());
        if (volleys != null) {
            volleys.removeIf(volley -> volley.caster == event.getEntity());
            if (volleys.isEmpty()) ACTIVE.remove(level.getServer());
        }
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) { ACTIVE.remove(event.getServer()); }
}
