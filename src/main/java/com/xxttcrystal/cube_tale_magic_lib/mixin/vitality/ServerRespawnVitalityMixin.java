package com.xxttcrystal.cube_tale_magic_lib.mixin.vitality;

import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerRespawnVitalityMixin {
    @Shadow public ServerPlayer player;

    @Inject(method = "handleClientCommand", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V"), cancellable = true)
    private void ctml$rejectLivingRespawn(ServerboundClientCommandPacket packet, CallbackInfo ci) {
        // The End credits use this packet for a non-death dimension transition; preserve that route.
        if (packet.getAction() == ServerboundClientCommandPacket.Action.PERFORM_RESPAWN
                && !player.wonGame && Vitality.isCritical(player)) ci.cancel();
    }
}
