package com.xxttcrystal.cube_tale_magic_lib.client;

import com.mojang.blaze3d.vertex.PoseStack;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.weapon.SpearItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import com.xxttcrystal.cube_tale_magic_lib.item.Spears;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.extensions.common.*;

@EventBusSubscriber(modid=CubeTaleMagicLib.MOD_ID,value=Dist.CLIENT)
public final class SpearPoses implements IClientItemExtensions {
    @SubscribeEvent public static void register(RegisterClientExtensionsEvent event) {
        event.registerItem(new SpearPoses(),BuiltInRegistries.ITEM.stream().filter(SpearItem.class::isInstance).toArray(Item[]::new));
    }
    @Override public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack, float partial, float equip, float swing) {
        boolean charge=player.isUsingItem() && player.getUsedItemHand()==(arm==player.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND);
        if (!charge && player.isAutoSpinAttack()) return false;
        int side=arm==HumanoidArm.RIGHT?1:-1;
        pose.translate(side*.56f,-.52f-(charge?0:1.95f*equip*.6f),-.72f);
        if(charge) SpearAnimation.firstUse(pose,arm,((SpearItem)stack.getItem()).material(),player.getTicksUsingItem()-1+partial,Spears.feedbackAge(player,partial));
        else SpearAnimation.firstAttack(pose,arm,swing);
        return true;
    }
    public static boolean poseArm(HumanoidModel<?> model,LivingEntity owner,HumanoidArm side,float partial) {
        InteractionHand hand=side==owner.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        if(!(owner.getItemInHand(hand).getItem() instanceof SpearItem spear)) return false;
        float time=owner.isUsingItem() && owner.getUsedItemHand()==hand?owner.getTicksUsingItem()+partial:0;
        SpearAnimation.armPose(side==HumanoidArm.RIGHT?model.rightArm:model.leftArm,model.head,side,spear.material(),time,owner.isFallFlying() || model.swimAmount>0);
        return true;
    }
    public static void heldItem(PoseStack pose,LivingEntity owner,HumanoidArm arm,ItemStack stack,float partial) {
        if(!(stack.getItem() instanceof SpearItem spear)) return;
        float swing=owner.getAttackAnim(partial);
        if(swing>0 && owner.getMainArm()==arm) SpearAnimation.thirdAttackItem(pose,swing);
        InteractionHand hand=arm==owner.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        if(owner.isUsingItem() && owner.getUsedItemHand()==hand)
            SpearAnimation.thirdUseItem(pose,arm,spear.material(),owner.getTicksUsingItem()+partial,Spears.feedbackAge(owner,partial),swing);
    }
}
