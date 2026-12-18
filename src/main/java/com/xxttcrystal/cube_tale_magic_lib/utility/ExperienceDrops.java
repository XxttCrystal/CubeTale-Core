package com.xxttcrystal.cube_tale_magic_lib.utility;

import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class ExperienceDrops {
    private ExperienceDrops() {}

    /** Round once for the permitted total, before splitting; never grants new drop eligibility. */
    public static int scaledTotal(int original, @Nullable LivingEntity killer) {
        if (original <= 0) return 0;
        double multiplier = killer == null ? 1 : ModAttributes.value(killer, "experience_multiplier");
        return scaledTotal(original, multiplier);
    }

    public static int scaledTotal(int original, double multiplier) {
        if (original <= 0 || !(multiplier > 0)) return 0;
        double scaled = original * multiplier;
        return scaled >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.floor(scaled);
    }

    /** Vanilla denomination/count semantics and persistence, bounded independently of total XP. */
    public static void award(ServerLevel level, Vec3 position, int total) {
        if (total <= 0) return;
        if (total <= 10_000) {
            ExperienceOrb.award(level, position, total);
            return;
        }
        int remaining = total;
        while (remaining > 0) {
            int denomination = ExperienceOrb.getExperienceValue(remaining);
            int count = remaining / denomination;
            remaining %= denomination;
            ExperienceOrb orb = new ExperienceOrb(level, position.x, position.y, position.z, denomination);
            ((GroupedExperienceOrb) orb).cubeMagic$setExperienceCount(count);
            level.addFreshEntity(orb);
        }
    }
}
