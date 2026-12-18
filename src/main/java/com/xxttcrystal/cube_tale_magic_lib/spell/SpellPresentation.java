package com.xxttcrystal.cube_tale_magic_lib.spell;

import com.xxttcrystal.cube_tale_magic_lib.api.animation.PlayerAnimations;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastEndReason;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCastContext;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCues;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellPhase;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellSound;
import net.minecraft.world.entity.LivingEntity;

/** Plays a spell's {@link SpellCues} at the pipeline's phase points. Server side only. */
final class SpellPresentation {
    private SpellPresentation() {}

    static void phase(SpellCastContext context, SpellPhase phase) {
        SpellCues cues = context.properties().cues();
        LivingEntity caster = context.caster();
        for (SpellSound sound : cues.sounds(phase)) play(caster, sound);
        cues.animation(phase).ifPresent(animation -> PlayerAnimations.play(caster, animation));
    }

    /** Loop sounds whose interval divides the ticks chanted so far (the first play is one interval in). */
    static void chantTick(SpellCastContext context) {
        var loops = context.properties().cues().sounds(SpellPhase.CHANT_LOOP);
        if (loops.isEmpty()) return;
        long elapsed = context.level().getGameTime() - context.startTick();
        if (elapsed <= 0) return;
        for (SpellSound sound : loops) if (elapsed % sound.interval() == 0) play(context.caster(), sound);
    }

    static void end(SpellCastContext context, CastEndReason reason) {
        if (reason == CastEndReason.LOGOUT || reason == CastEndReason.UNLOADED) return;
        SpellCues cues = context.properties().cues();
        phase(context, reason == CastEndReason.COMPLETED ? SpellPhase.COMPLETE : SpellPhase.INTERRUPT);
        // A chant animation ends with the cast, unless a resolve animation took over and finishes on its own.
        boolean resolveTookOver = context.resolveCount() > 0 && cues.animation(SpellPhase.RESOLVE).isPresent();
        if (!resolveTookOver && cues.animation(SpellPhase.COMPLETE).isEmpty() && cues.animation(SpellPhase.INTERRUPT).isEmpty())
            cues.animation(SpellPhase.CHANT_START).ifPresent(animation -> PlayerAnimations.stop(context.caster(), animation));
    }

    private static void play(LivingEntity caster, SpellSound sound) {
        float pitch = sound.pitch();
        if (sound.pitchVariance() > 0) pitch += (caster.getRandom().nextFloat() * 2 - 1) * sound.pitchVariance();
        caster.level().playSound(null, caster.getX(), caster.getEyeY(), caster.getZ(), sound.resolve(),
                caster.getSoundSource(), sound.volume(), Math.max(0.01f, pitch));
    }
}
