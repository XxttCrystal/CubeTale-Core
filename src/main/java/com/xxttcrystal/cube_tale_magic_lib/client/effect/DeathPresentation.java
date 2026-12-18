package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;

public final class DeathPresentation {
    private static final List<Predicate<Entity>> REPLACEMENTS = new ArrayList<>();
    private DeathPresentation() {}

    public static void register(Predicate<Entity> hidden) { REPLACEMENTS.add(hidden); }

    public static boolean hidden(Entity entity) {
        if (EntityAshRenderer.suppresses(entity)) return true;
        for (var replacement : REPLACEMENTS) if (replacement.test(entity)) return true;
        return false;
    }
}
