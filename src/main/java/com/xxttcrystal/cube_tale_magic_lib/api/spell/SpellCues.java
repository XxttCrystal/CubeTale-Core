package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * Presentation bound to cast phases: sound resources and player animations. The pipeline plays them for every caster
 * on the server, heard and seen by nearby players, so spells do not play sounds or animations for these moments.
 * Animations are ids of {@code assets/<ns>/player_animations/<path>.json}, see
 * {@link com.xxttcrystal.cube_tale_magic_lib.api.animation.PlayerAnimations}. A looping or holding animation started
 * at {@link SpellPhase#CHANT_START} is stopped (with its fade-out) when the cast ends.
 */
public record SpellCues(Map<SpellPhase, List<SpellSound>> sounds, Map<SpellPhase, ResourceLocation> animations) {
    public static final SpellCues EMPTY = new SpellCues(Map.of(), Map.of());

    public SpellCues {
        Map<SpellPhase, List<SpellSound>> copy = new EnumMap<>(SpellPhase.class);
        sounds.forEach((phase, list) -> copy.put(phase, List.copyOf(list)));
        sounds = Map.copyOf(copy);
        animations = Map.copyOf(animations);
    }

    public List<SpellSound> sounds(SpellPhase phase) { return sounds.getOrDefault(phase, List.of()); }

    public Optional<ResourceLocation> animation(SpellPhase phase) { return Optional.ofNullable(animations.get(phase)); }

    public SpellCues withSound(SpellPhase phase, SpellSound sound) {
        Map<SpellPhase, List<SpellSound>> map = new EnumMap<>(SpellPhase.class);
        map.putAll(sounds);
        List<SpellSound> list = new ArrayList<>(sounds(phase));
        list.add(sound);
        map.put(phase, list);
        return new SpellCues(map, animations);
    }

    public SpellCues withAnimation(SpellPhase phase, ResourceLocation animation) {
        Map<SpellPhase, ResourceLocation> map = new EnumMap<>(SpellPhase.class);
        map.putAll(animations);
        map.put(phase, animation);
        return new SpellCues(sounds, map);
    }
}
