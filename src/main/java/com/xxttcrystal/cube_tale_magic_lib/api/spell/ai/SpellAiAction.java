package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import com.mojang.serialization.Codec;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.SpellAiProfile;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Immutable action definition. Evaluation is read-only; sessions are local to a single controller. */
public interface SpellAiAction {
    Codec<SpellAiAction> CODEC = Codec.lazyInitialized(SpellAiActions::codec);

    SpellAiActionType<?> type();
    Check check(Context context);
    @Nullable Session start(Context context);
    default int cooldownTicks() { return 20; }

    record Context(LivingEntity caster, @Nullable LivingEntity target, @Nullable Vec3 position,
                   SpellAiProfile.Behavior behavior, SpellAiProfile.Combat combat) {}

    record Check(State state, String reason) {
        public enum State { READY, POSITION, UNAVAILABLE }
        public static final Check READY = new Check(State.READY, "ready");
        public static Check position(String reason) { return new Check(State.POSITION, reason); }
        public static Check reject(String reason) { return new Check(State.UNAVAILABLE, reason); }
    }

    interface Session {
        enum Step { RUNNING, COMPLETE, FAILED }
        Step tick();
        default void stop() {}
        default String phase() { return "active"; }
    }
}
