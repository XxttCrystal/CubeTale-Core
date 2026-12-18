package com.xxttcrystal.cube_tale_magic_lib.spell.ai;

import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;

/** Optional Mob adapter. Brain-based mobs should call SpellAi.tickExternal from their own behavior. */
public final class SpellCastingGoal extends Goal {
    private final SpellAiController controller;
    public SpellCastingGoal(SpellAiController controller) {
        this.controller = controller;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }
    @Override public boolean canUse() { return controller.wantsControl(); }
    @Override public boolean canContinueToUse() { return controller.wantsControl(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }
    @Override public void start() { controller.tick(); }
    @Override public void tick() { controller.tick(); }
    @Override public void stop() { controller.stop(); }
}
