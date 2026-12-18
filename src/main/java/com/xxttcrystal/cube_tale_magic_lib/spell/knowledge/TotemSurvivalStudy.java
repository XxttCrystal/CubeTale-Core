package com.xxttcrystal.cube_tale_magic_lib.spell.knowledge;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/** Transient correlation of successful totem protection with its complete transformed player hurt call. */
public final class TotemSurvivalStudy {
    private static final ThreadLocal<Deque<DamageCall>> CALLS = ThreadLocal.withInitial(ArrayDeque::new);

    private TotemSurvivalStudy() {}

    public static DamageCall begin(ServerPlayer player) {
        DamageCall call = new DamageCall(player);
        CALLS.get().push(call);
        return call;
    }

    /** Called only after checkTotemDeathProtection has returned true, with its current final damage container. */
    public static void protectedByTotem(LivingEntity entity, DamageSource source, float finalDamage) {
        if (!(entity instanceof ServerPlayer) || !entity.isAlive()) return;
        for (DamageCall call : CALLS.get()) {
            if (call.player == entity) {
                call.protections.add(new Protection(source, finalDamage));
                return;
            }
        }
        if (CALLS.get().isEmpty()) CALLS.remove();
    }

    public static final class DamageCall implements AutoCloseable {
        private final ServerPlayer player;
        private final List<Protection> protections = new ArrayList<>();
        private boolean closed;

        private DamageCall(ServerPlayer player) { this.player = player; }

        /** Invoke only after the complete DamageTransforms call, including secondary damage, returns normally. */
        public void completed(boolean accepted) {
            if (!accepted || !player.isAlive() || protections.isEmpty()) return;
            boolean foundThis = false;
            for (DamageCall call : CALLS.get()) {
                if (call == this) {
                    foundThis = true;
                } else if (foundThis && call.player == player) {
                    // A secondary or nested hurt may succeed before a later component kills the player.
                    call.protections.addAll(protections);
                    return;
                }
            }
            for (Protection protection : List.copyOf(protections))
                SpellStudyTriggers.DAMAGE_TOTEM_SURVIVAL.get().trigger(
                        player, protection.source(), protection.finalDamage());
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            CALLS.get().removeFirstOccurrence(this);
            if (CALLS.get().isEmpty()) CALLS.remove();
        }
    }

    private record Protection(DamageSource source, float finalDamage) {}
}
