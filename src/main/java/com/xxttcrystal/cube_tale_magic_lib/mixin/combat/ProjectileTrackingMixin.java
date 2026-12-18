package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import com.xxttcrystal.cube_tale_magic_lib.combat.ProjectileVelocityPayload;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.ProjectileCombat;
import java.util.function.Consumer;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.neoforge.network.bundle.PacketAndPayloadAcceptor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerEntity.class)
public abstract class ProjectileTrackingMixin {
    @Shadow @Final private Entity entity;

    @Inject(method = "sendPairingData", at = @At("HEAD"))
    private void cubeMagic$finishLaunchBeforePairing(ServerPlayer player,
            PacketAndPayloadAcceptor<ClientGamePacketListener> packets, CallbackInfo ci) {
        // Constructor-launched fireballs can be tracked before their first entity tick.
        if (entity instanceof Projectile projectile) ProjectileCombat.launch(projectile);
    }

    @Inject(method = "sendPairingData", at = @At("TAIL"))
    private void cubeMagic$fullPairingVelocity(ServerPlayer player,
            PacketAndPayloadAcceptor<ClientGamePacketListener> packets, CallbackInfo ci) {
        // Appended inside the pairing bundle, after entity creation and every vanilla motion packet.
        if (entity instanceof Projectile projectile) packets.accept(ProjectileVelocityPayload.of(projectile));
    }

    @Redirect(method = {"sendChanges", "broadcastAndSend"},
            at = @At(value = "INVOKE", target = "Ljava/util/function/Consumer;accept(Ljava/lang/Object;)V"))
    private void cubeMagic$fullUpdatedVelocity(Consumer<Packet<?>> receiver, Object value) {
        Packet<?> packet = (Packet<?>)value;
        receiver.accept(packet);
        // Includes the motion+power bundle used by fireballs and the hurtMarked path.
        if (entity instanceof Projectile projectile && cubeMagic$containsMotion(packet))
            receiver.accept(new ClientboundCustomPayloadPacket(ProjectileVelocityPayload.of(projectile)));
    }

    @Unique
    private static boolean cubeMagic$containsMotion(Packet<?> packet) {
        if (packet instanceof ClientboundSetEntityMotionPacket) return true;
        if (packet instanceof BundlePacket<?> bundle)
            for (Packet<?> child : bundle.subPackets()) if (cubeMagic$containsMotion(child)) return true;
        return false;
    }
}
