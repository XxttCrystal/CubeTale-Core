package com.xxttcrystal.cube_tale_magic_lib.mixin.effect;

import com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class StunnedPacketsMixin {
    @Shadow public abstract ServerPlayer getPlayer();
    @Shadow public abstract void ackBlockChangesUpTo(int sequence);

    private boolean cubeMagic$locked() {
        ServerPlayer player = getPlayer();
        return player.server.isSameThread() && ActionRestrictions.stunned(player);
    }

    @Inject(method = {"handleContainerClick", "handleContainerButtonClick", "handleSetCreativeModeSlot",
            "handlePlaceRecipe", "handlePickItem", "handleSetCarriedItem"}, at = @At("HEAD"), cancellable = true)
    private void cubeMagic$blockFrozenInventory(CallbackInfo callback) {
        if (getPlayer().server.isSameThread()
                && (com.xxttcrystal.cube_tale_magic_lib.effect.ColdEffects.frozen(getPlayer())
                || com.xxttcrystal.cube_tale_magic_lib.api.effect.PlayerRescue.downed(getPlayer()))) {
            getPlayer().containerMenu.sendAllDataToRemote();
            callback.cancel();
        }
    }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$acceptLookOnly(ServerboundMovePlayerPacket packet, CallbackInfo callback) {
        if (!getPlayer().server.isSameThread() || !ActionRestrictions.immobilized(getPlayer())) return;
        ServerPlayer player = getPlayer();
        float yaw = packet.getYRot(player.getYRot()), pitch = packet.getXRot(player.getXRot());
        if (Float.isFinite(yaw) && Float.isFinite(pitch)) {
            player.setYRot(Mth.wrapDegrees(yaw));
            player.setXRot(Mth.wrapDegrees(pitch));
        }
        callback.cancel();
    }

    @Inject(method = "handleMoveVehicle", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$rejectVehicleControl(ServerboundMoveVehiclePacket packet, CallbackInfo callback) {
        if (!cubeMagic$locked()) return;
        ServerPlayer player = getPlayer();
        if (player.isPassenger()) player.connection.send(new ClientboundMoveVehiclePacket(player.getRootVehicle()));
        callback.cancel();
    }

    @Inject(method = {"handlePlayerInput", "handleInteract", "handleAnimate"}, at = @At("HEAD"), cancellable = true)
    private void cubeMagic$blockAction(CallbackInfo callback) {
        if (cubeMagic$locked()) callback.cancel();
    }

    @Inject(method = "handlePlayerAction", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$blockMining(ServerboundPlayerActionPacket packet, CallbackInfo callback) {
        if (!cubeMagic$locked()) return;
        if (com.xxttcrystal.cube_tale_magic_lib.effect.ColdEffects.frozen(getPlayer())
                || com.xxttcrystal.cube_tale_magic_lib.api.effect.PlayerRescue.downed(getPlayer())) {
            ackBlockChangesUpTo(packet.getSequence());
            callback.cancel();
            return;
        }
        switch (packet.getAction()) {
            case START_DESTROY_BLOCK, ABORT_DESTROY_BLOCK, STOP_DESTROY_BLOCK -> {
                ackBlockChangesUpTo(packet.getSequence());
                var player = getPlayer();
                if (player.level().hasChunkAt(packet.getPos()))
                    player.connection.send(new ClientboundBlockUpdatePacket(player.level(), packet.getPos()));
                callback.cancel();
            }
            case RELEASE_USE_ITEM -> callback.cancel();
            default -> { }
        }
    }

    @Inject(method = "handleUseItem", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$blockUse(ServerboundUseItemPacket packet, CallbackInfo callback) {
        if (!cubeMagic$locked()) return;
        ackBlockChangesUpTo(packet.getSequence());
        callback.cancel();
    }

    @Inject(method = "handleUseItemOn", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$blockBlockUse(ServerboundUseItemOnPacket packet, CallbackInfo callback) {
        if (!cubeMagic$locked()) return;
        ackBlockChangesUpTo(packet.getSequence());
        var hit = packet.getHitResult();
        var pos = hit.getBlockPos();
        var player = getPlayer();
        if (player.level().hasChunkAt(pos)) player.connection.send(new ClientboundBlockUpdatePacket(player.level(), pos));
        var adjacent = pos.relative(hit.getDirection());
        if (player.level().hasChunkAt(adjacent)) player.connection.send(new ClientboundBlockUpdatePacket(player.level(), adjacent));
        callback.cancel();
    }
}
