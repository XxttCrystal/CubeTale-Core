package com.xxttcrystal.cube_tale_magic_lib.mixin.compat;

import com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions;
import com.xxttcrystal.cube_tale_magic_lib.api.player.PlayerGameplayPayloadEvent;
import com.xxttcrystal.cube_tale_magic_lib.combat.CombatRollProtection;
import net.combat_roll.CombatRollMod;
import net.combat_roll.network.Packets;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.combat_roll.network.ServerNetwork", remap = false)
abstract class CombatRollServerMixin {
    @Inject(method = "handleRollPublish", at = @At("HEAD"), cancellable = true)
    private static void cubeMagic$validateRoll(Packets.RollPublish packet, MinecraftServer server,
                                              ServerPlayer player, CallbackInfo callback) {
        if (ActionRestrictions.stunned(player) || !CombatRollProtection.canBegin(player, CombatRollMod.config.roll_duration)
                || !PlayerGameplayPayloadEvent.allows(player, packet)) callback.cancel();
    }
}
