package com.xxttcrystal.cube_tale_magic_lib.api.spell;

/**
 * Points of the cast lifecycle that sounds and animations bind to (see {@link SpellCues}). The pipeline runs them on
 * the server:
 * <ul>
 * <li>{@link #CHANT_START}: a chant, charge or channel begins (not for instant casts).</li>
 * <li>{@link #CHANT_LOOP}: repeated while chanting, every {@link SpellSound#interval()} ticks.</li>
 * <li>{@link #RESOLVE}: each time the spell takes effect, after {@link Spell#onResolve}.</li>
 * <li>{@link #COMPLETE}: the cast ended with {@link CastEndReason#COMPLETED}.</li>
 * <li>{@link #INTERRUPT}: any other end reason except logout and unloading.</li>
 * </ul>
 */
public enum SpellPhase { CHANT_START, CHANT_LOOP, RESOLVE, COMPLETE, INTERRUPT }
