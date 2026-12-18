package com.xxttcrystal.cube_tale_magic_lib.api.weapon;

import com.xxttcrystal.cube_tale_magic_lib.item.Spears;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;

public class SpearItem extends TieredItem {
    public enum Material {
        WOOD(Tiers.WOOD,0,13,15,100,14,200,300,.7), STONE(Tiers.STONE,1,15,14,90,10,180,275,.82),
        IRON(Tiers.IRON,2,19,12,50,8,135,225,.95), GOLD(Tiers.GOLD,0,19,14,70,10,170,275,.7),
        DIAMOND(Tiers.DIAMOND,3,21,10,60,7.5,130,200,1.075), NETHERITE(Tiers.NETHERITE,4,23,8,50,7,110,175,1.2);
        public final Tier tier;
        public final int damageBonus, swingTicks, delay, dismountTicks, knockbackTicks, damageTicks;
        public final double dismountSpeed, multiplier;
        Material(Tier tier, int damage, int swing, int delay, int dismount, double speed, int knockback, int duration, double multiplier) {
            this.tier=tier; damageBonus=damage; swingTicks=swing; this.delay=delay; dismountTicks=dismount; dismountSpeed=speed;
            knockbackTicks=knockback; damageTicks=duration; this.multiplier=multiplier;
        }
        public Properties properties() {
            var stats = ItemAttributeModifiers.builder()
                    .add(Attributes.ATTACK_DAMAGE,new AttributeModifier(BASE_ATTACK_DAMAGE_ID,damageBonus,AttributeModifier.Operation.ADD_VALUE),EquipmentSlotGroup.MAINHAND)
                    .add(Attributes.ATTACK_SPEED,new AttributeModifier(BASE_ATTACK_SPEED_ID,20.0/swingTicks-4,AttributeModifier.Operation.ADD_VALUE),EquipmentSlotGroup.MAINHAND);
            var props = new Properties().durability(tier.getUses()).attributes(stats.build());
            return this==NETHERITE ? props.fireResistant() : props;
        }
    }
    private final Material material;
    public SpearItem(Material material, Properties properties) { super(material.tier, properties); this.material=material; }
    public Material material() { return material; }
    @Override public boolean shouldCauseReequipAnimation(ItemStack oldStack,ItemStack newStack,boolean slotChanged) {
        return !ItemStack.isSameItem(oldStack,newStack);
    }
    @Override public boolean supportsEnchantment(ItemStack stack,net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment) {
        return enchantment.is(com.xxttcrystal.cube_tale_magic_lib.item.SpearEnchantments.MELEE) || super.supportsEnchantment(stack,enchantment);
    }
    @Override public boolean isPrimaryItemFor(ItemStack stack,net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment) {
        return enchantment.is(com.xxttcrystal.cube_tale_magic_lib.item.SpearEnchantments.MELEE) || super.isPrimaryItemFor(stack,enchantment);
    }
    @Override public boolean onLeftClickEntity(ItemStack stack, Player player, net.minecraft.world.entity.Entity ignored) {
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) Spears.jab(serverPlayer);
        return true;
    }
    @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.SPEAR; }
    @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return 72000; }
    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(player.getItemInHand(hand));
        player.startUsingItem(hand);
        if (!level.isClientSide) {
            Spears.endCharge(player);
            com.xxttcrystal.cube_tale_magic_lib.item.SpearSounds.play(player,this,"use");
        }
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }
    @Override public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        if (level instanceof ServerLevel && user.getUsedItemHand()==InteractionHand.MAIN_HAND)
            Spears.charge(user, stack, this, getUseDuration(stack,user)-remaining);
    }
    @Override public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int remaining) {
        if (!level.isClientSide) Spears.endCharge(user);
    }
}
