package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastEndReason;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline;
import com.xxttcrystal.cube_tale_magic_lib.combat.CombatRollProtection;
import java.util.ArrayList;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import net.minecraft.world.entity.LivingEntity;

/** Common movement and action policies shared by gameplay effects and integration hooks. */
public final class ActionRestrictions {
    private static final List<Policy> POLICIES = new ArrayList<>();
    private static final List<Predicate<LivingEntity>> IMMUNITIES = new ArrayList<>();

    private ActionRestrictions() {}

    public static void register(Predicate<LivingEntity> stunned, ToDoubleFunction<LivingEntity> rollMultiplier) {
        POLICIES.add(new Policy(stunned, rollMultiplier));
    }

    public static boolean stunned(LivingEntity entity) {
        return PlayerRescue.downed(entity) || immobilized(entity);
    }

    /** Unlike a stun, being downed keeps PlayerRevive's crawl and give-up controls. */
    public static boolean immobilized(LivingEntity entity) {
        if (controlImmune(entity)) return false;
        for (Policy policy : POLICIES) if (policy.stunned().test(entity)) return true;
        return false;
    }

    public static double rollMultiplier(LivingEntity entity) {
        if (PlayerRescue.downed(entity)) return 0;
        if (controlImmune(entity)) return 1;
        double value = 1;
        for (Policy policy : POLICIES) value *= policy.rollMultiplier().applyAsDouble(entity);
        return value;
    }

    public static void interrupt(LivingEntity entity) {
        if (controlImmune(entity)) return;
        if (entity.isUsingItem()) entity.stopUsingItem();
        entity.setJumping(false);
        if (entity.level().isClientSide) return;
        SpellPipeline.interruptForStun(entity);
        if (entity instanceof ServerPlayer player && ModList.get().isLoaded("combat_roll")) {
            CombatRollProtection.interrupt(player);
            // The roll moves the local player only. Restore the server's physical velocity, including knockback.
            if (player.connection != null) player.connection.send(new ClientboundSetEntityMotionPacket(player));
        }
    }

    public static void registerControlImmunity(Predicate<LivingEntity> immune) { IMMUNITIES.add(immune); }

    public static boolean controlImmune(LivingEntity entity) {
        for (var predicate : IMMUNITIES) if (predicate.test(entity)) return true;
        return false;
    }

    private record Policy(Predicate<LivingEntity> stunned, ToDoubleFunction<LivingEntity> rollMultiplier) {}
}
