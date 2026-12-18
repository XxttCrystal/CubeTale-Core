package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.List;
import java.util.Objects;

/** Validation and lookup helpers for a spell's immutable form definitions. */
public final class SpellForms {
    private SpellForms() {}

    public static List<SpellForm> normalize(List<SpellForm> forms) {
        Objects.requireNonNull(forms, "forms");
        if (forms.isEmpty()) return List.of(SpellForm.DEFAULT);
        var copy = List.copyOf(forms);
        for (int i = 0; i < copy.size(); i++) {
            if (copy.get(i) == null) throw new IllegalArgumentException("form " + i + " is null");
            for (int j = 0; j < i; j++) if (copy.get(i).id().equals(copy.get(j).id()))
                throw new IllegalArgumentException("duplicate spell form id " + copy.get(i).id());
        }
        return copy;
    }

    public static int clamp(Spell spell, int index) {
        int count = normalize(spell.forms()).size();
        return Math.max(0, Math.min(count - 1, index));
    }

    public static int cycle(Spell spell, int current, int direction) {
        if (direction == 0) return clamp(spell, current);
        int count = normalize(spell.forms()).size();
        return Math.floorMod(clamp(spell, current) + (direction > 0 ? 1 : -1), count);
    }

    public static SpellForm at(Spell spell, int index) {
        return normalize(spell.forms()).get(clamp(spell, index));
    }
}
