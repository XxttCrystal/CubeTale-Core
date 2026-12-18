package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import com.xxttcrystal.cube_tale_magic_lib.api.player.PlayerGameplayPayloadEvent;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastEndReason;
import com.xxttcrystal.cube_tale_magic_lib.combat.CombatRollProtection;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Optional PlayerRevive bridge. The external attachment remains the sole source of rescue state. */
public final class PlayerRescue {
    private PlayerRescue() {}

    public static boolean downed(LivingEntity entity) {
        return entity instanceof Player player && ModList.get().isLoaded("playerrevive") && Bridge.downed(player);
    }

    /** The cause saved at knockout, independent of later hits received while crawling. */
    public static java.util.Optional<net.minecraft.world.damagesource.DamageSource> downingSource(ServerPlayer player) {
        return downed(player) ? java.util.Optional.ofNullable(Bridge.source(player)) : java.util.Optional.empty();
    }

    /** Adds a fraction of the configured full rescue bar, respecting other helpers' progress. */
    public static boolean assist(ServerPlayer player, double fraction) {
        if (!downed(player) || !(fraction > 0) || !Double.isFinite(fraction)) return false;
        return Bridge.assist(player, Math.min(1, fraction));
    }

    public static void register() {
        if (!ModList.get().isLoaded("playerrevive")) return;
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerGameplayPayloadEvent event) -> {
            if (downed(event.player())) event.setCanceled(true);
        });
        // PlayerRevive intercepts the death before it can be confirmed by vanilla.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, (LivingDeathEvent event) -> {
            if (event.isCanceled() && event.getEntity() instanceof ServerPlayer player && downed(player)) {
                interrupt(player);
                if (ModList.get().isLoaded("combat_roll")) CombatRollProtection.interrupt(player);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerTickEvent.Pre event) -> {
            if (event.getEntity() instanceof ServerPlayer player && downed(player)) interrupt(player);
        });
    }

    private static void interrupt(ServerPlayer player) {
        SpellPipeline.cancel(player, CastEndReason.INTERRUPTED_CONDITION);
        if (player.isUsingItem()) player.stopUsingItem();
        if (player.containerMenu != player.inventoryMenu) player.closeContainer();
    }

    private static final class Bridge {
        static net.minecraft.world.damagesource.DamageSource source(ServerPlayer player) {
            return team.creative.playerrevive.server.PlayerReviveServer.getBleeding(player).getSource(player.registryAccess());
        }

        static boolean downed(Player player) {
            var bleeding = player.getExistingDataOrNull(team.creative.playerrevive.PlayerRevive.BLEEDING);
            return bleeding != null && bleeding.isBleeding();
        }

        static boolean assist(ServerPlayer player, double fraction) {
            var bleeding = team.creative.playerrevive.server.PlayerReviveServer.getBleeding(player);
            if (bleeding.bledOut()) return false;
            double total = team.creative.playerrevive.PlayerRevive.CONFIG.revive.requiredReviveProgress;
            // IBleeding exposes no setter in 2.1.3. Round-trip only its progress field on the same
            // attachment to preserve the damage source, active helpers, timers and combat history.
            var tag = bleeding.serializeNBT(player.registryAccess());
            double next = Math.min(total, bleeding.getProgress() + total * fraction);
            tag.putFloat("progress", (float) next);
            bleeding.deserializeNBT(player.registryAccess(), tag);
            if (next >= total) team.creative.playerrevive.server.PlayerReviveServer.revive(player);
            else team.creative.playerrevive.server.PlayerReviveServer.sendUpdatePacket(player);
            return true;
        }
    }
}
