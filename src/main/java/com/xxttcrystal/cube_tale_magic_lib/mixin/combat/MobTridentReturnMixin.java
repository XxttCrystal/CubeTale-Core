package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.MobAmmo;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.MobRangedItems;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ThrownTrident.class)
public abstract class MobTridentReturnMixin extends AbstractArrow {
    protected MobTridentReturnMixin(EntityType<? extends AbstractArrow> type, Level level) { super(type, level); }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$recoverForMob(CallbackInfo callback) {
        if (level().isClientSide() || pickup != Pickup.ALLOWED || !getPersistentData().contains(MobRangedItems.TRIDENT_HAND)
                || !(getOwner() instanceof Mob mob) || !mob.isAlive()) return;
        if (isNoPhysics() ? position().distanceToSqr(mob.getEyePosition()) > 1.44
                : !inGround || position().distanceToSqr(mob.position()) > 2.25) return;
        var hand = getPersistentData().getInt(MobRangedItems.TRIDENT_HAND) == InteractionHand.OFF_HAND.ordinal()
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        var recovered = getPickupItem();
        var remainder = MobAmmo.inHand(mob, hand).restore(recovered);
        if (!remainder.isEmpty() && spawnAtLocation(remainder) == null) return;
        discard();
        callback.cancel();
    }
}
