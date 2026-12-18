package com.xxttcrystal.cube_tale_magic_lib.mixin.utility;

import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.utility.ChargeState;
import com.xxttcrystal.cube_tale_magic_lib.utility.ChargeSyncPayload;
import com.xxttcrystal.cube_tale_magic_lib.utility.ChargeSyncRequestPayload;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.neoforged.neoforge.network.PacketDistributor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces only vanilla's one-tick decrement, preserving use hooks and their cancellation. */
@Mixin(LivingEntity.class)
public abstract class LivingChargeMixin implements ChargeState {
    @Shadow protected ItemStack useItem;
    @Shadow protected int useItemRemaining;
    @Unique private double cubeMagic$chargeFraction;
    @Unique private ItemStack cubeMagic$activeUseStack = ItemStack.EMPTY;
    @Unique private int cubeMagic$activeUseSlot = -1;
    @Unique private int cubeMagic$chargeStep;
    @Unique private int cubeMagic$lastUseTick = Integer.MIN_VALUE;
    @Unique private long cubeMagic$chargeSession;
    @Unique private int cubeMagic$chargeHand;
    @Unique private boolean cubeMagic$startingUse;
    @Unique private boolean cubeMagic$initialCorrection;
    @Unique private double cubeMagic$lastChargeSpeed = Double.NaN;

    @Inject(method = "startUsingItem", at = @At("HEAD"))
    private void cubeMagic$beforeStartUse(InteractionHand hand, CallbackInfo ci) {
        cubeMagic$startingUse = !((LivingEntity) (Object) this).isUsingItem();
    }

    @Inject(method = "startUsingItem", at = @At("TAIL"))
    private void cubeMagic$startUseSession(InteractionHand hand, CallbackInfo ci) {
        if (cubeMagic$startingUse && !useItem.isEmpty()) {
            cubeMagic$chargeSession++;
            cubeMagic$chargeHand = hand.ordinal();
            cubeMagic$activeUseStack = useItem;
            LivingEntity entity = (LivingEntity) (Object) this;
            cubeMagic$activeUseSlot = entity instanceof Player player ? player.getInventory().selected : -1;
            cubeMagic$resetChargeProgress();
            cubeMagic$initialCorrection = true;
        }
        cubeMagic$startingUse = false;
    }

    @Inject(method = "stopUsingItem", at = @At("TAIL"))
    private void cubeMagic$endUseSession(CallbackInfo ci) {
        cubeMagic$resetChargeProgress();
        cubeMagic$activeUseStack = ItemStack.EMPTY;
        cubeMagic$activeUseSlot = -1;
    }

    @Unique
    private void cubeMagic$resetChargeProgress() {
        cubeMagic$chargeFraction = 0;
        cubeMagic$chargeStep = 0;
        cubeMagic$lastChargeSpeed = Double.NaN;
    }

    @Inject(method = "updateUsingItem", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$advanceChargeOnce(ItemStack stack, CallbackInfo ci) {
        LivingEntity entity = (LivingEntity) (Object) this;
        int hand = entity.getUsedItemHand().ordinal();
        int slot = entity instanceof Player player ? player.getInventory().selected : -1;
        if (!cubeMagic$activeUseStack.isEmpty() && (cubeMagic$activeUseStack != stack
                || cubeMagic$chargeHand != hand
                || hand == InteractionHand.MAIN_HAND.ordinal() && slot != cubeMagic$activeUseSlot)) {
            // Vanilla permits identical items to continue across a slot swap; start fresh progress.
            cubeMagic$chargeSession++;
            cubeMagic$resetChargeProgress();
            cubeMagic$initialCorrection = true;
            useItemRemaining = stack.getUseDuration(entity);
        }
        cubeMagic$activeUseStack = stack;
        cubeMagic$activeUseSlot = slot;
        cubeMagic$chargeHand = hand;
        // releaseUsingItem can enter the tick path for a second time in the same real tick.
        if (cubeMagic$lastUseTick == entity.tickCount) {
            ci.cancel();
            return;
        }
        cubeMagic$lastUseTick = entity.tickCount;
        double speed = ModAttributes.value(entity, "charge_speed");
        double progress = Math.max(0, Math.min(Integer.MAX_VALUE, speed)) + cubeMagic$chargeFraction;
        cubeMagic$chargeStep = (int) Math.min(Integer.MAX_VALUE, Math.floor(progress));
        cubeMagic$chargeFraction = progress - Math.floor(progress);
    }

    @ModifyConstant(method = "updateUsingItem", constant = @Constant(intValue = 1, ordinal = 0))
    private int cubeMagic$effectiveDecrement(int vanillaDecrement) {
        // Modify the subtraction itself: its duplicated result feeds both the field write and <=0.
        // Redirecting only the write leaves completion testing the old one-tick result.
        if (useItemRemaining <= 0) return vanillaDecrement;
        LivingEntity entity = (LivingEntity) (Object) this;
        int minimum = 0;
        int duration = useItem.getUseDuration(entity);
        if (useItem.getItem() instanceof BowItem) {
            minimum = Math.max(1, duration - BowItem.MAX_DRAW_DURATION);
        } else if (useItem.getItem() instanceof TridentItem) {
            minimum = Math.max(1, duration - 10);
        } else if (useItem.useOnRelease()) {
            minimum = 1;
        }
        minimum = Math.min(minimum, useItemRemaining);
        return Math.min(cubeMagic$chargeStep, useItemRemaining - minimum);
    }

    @Inject(method = "updateUsingItem", at = @At("TAIL"))
    private void cubeMagic$syncCharge(ItemStack stack, CallbackInfo ci) {
        LivingEntity entity = (LivingEntity) (Object) this;
        if (entity instanceof Player player && player.isLocalPlayer() && entity.isUsingItem() && !useItem.isEmpty()) {
            double speed = ModAttributes.value(entity, "charge_speed");
            if (cubeMagic$initialCorrection || entity.tickCount % 5 == 0 || speed != cubeMagic$lastChargeSpeed) {
                PacketDistributor.sendToServer(new ChargeSyncRequestPayload(cubeMagic$chargeSession,
                        cubeMagic$chargeHand, BuiltInRegistries.ITEM.getKey(useItem.getItem())));
                cubeMagic$initialCorrection = false;
                cubeMagic$lastChargeSpeed = speed;
            }
        }
    }

    @Override
    public void cubeMagic$replyCharge(long predictionSession) {
        LivingEntity entity = (LivingEntity) (Object) this;
        if (entity instanceof ServerPlayer player && entity.isUsingItem() && !useItem.isEmpty()) {
            PacketDistributor.sendToPlayer(player, new ChargeSyncPayload(predictionSession,
                    entity.getUsedItemHand().ordinal(), BuiltInRegistries.ITEM.getKey(useItem.getItem()),
                    useItemRemaining, cubeMagic$chargeFraction));
        }
    }

    @Override
    public void cubeMagic$correctCharge(long session, int hand, ResourceLocation item, int remaining, double fraction) {
        LivingEntity entity = (LivingEntity) (Object) this;
        if (!entity.level().isClientSide || !entity.isUsingItem() || useItem.isEmpty()
                || session != cubeMagic$chargeSession || hand != entity.getUsedItemHand().ordinal()
                || !item.equals(BuiltInRegistries.ITEM.getKey(useItem.getItem()))) return;
        useItemRemaining = Math.max(0, remaining);
        cubeMagic$chargeFraction = Double.isFinite(fraction) ? Math.clamp(fraction, 0, Math.nextDown(1.0)) : 0;
    }
}
