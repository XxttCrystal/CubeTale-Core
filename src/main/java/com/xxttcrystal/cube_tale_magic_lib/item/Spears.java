package com.xxttcrystal.cube_tale_magic_lib.item;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.CombatActions;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageHelper;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions;
import com.xxttcrystal.cube_tale_magic_lib.api.player.PlayerGameplayPayloadEvent;
import com.xxttcrystal.cube_tale_magic_lib.api.weapon.SpearItem;
import com.xxttcrystal.cube_tale_magic_lib.api.weapon.SpearItem.Material;
import java.util.*;
import net.minecraft.core.registries.Registries;

import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;

import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.*;

public final class Spears {
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(CubeTaleMagicLib.MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> DATA=DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES,CubeTaleMagicLib.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>,AttachmentType<Map<Integer,Long>>> CONTACTS=DATA.register("spear_contacts",()->AttachmentType.<Map<Integer,Long>>builder(()->new HashMap<>()).build());
    private static final DeferredHolder<AttachmentType<?>,AttachmentType<Long>> LAST_HIT=DATA.register("spear_hit_time",()->AttachmentType.builder(()->-1L).sync(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG).build());
    public static float feedbackAge(LivingEntity user,float partial) {
        Long time=user.getExistingDataOrNull(LAST_HIT);
        return time==null || time<0 ? 0 : user.level().getGameTime()-time+partial;
    }
    public static final TagKey<Item> TAG=TagKey.create(Registries.ITEM,id("spears"));
    public static final ResourceKey<Enchantment> LUNGE=ResourceKey.create(Registries.ENCHANTMENT,id("lunge"));
    public static final List<DeferredItem<SpearItem>> STANDARD=List.of(item("wooden",Material.WOOD),item("stone",Material.STONE),item("iron",Material.IRON),item("golden",Material.GOLD),item("diamond",Material.DIAMOND),item("netherite",Material.NETHERITE));
    private static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID,name); }
    private static DeferredItem<SpearItem> item(String name, Material material) { return ITEMS.register(name+"_spear",()->new SpearItem(material,material.properties())); }
    public static void register(IEventBus bus) {
        ITEMS.register(bus); DATA.register(bus); SpearSounds.register(bus); SpearEnchantments.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event)->{
            if(event.getTabKey()==CreativeModeTabs.COMBAT) for(var item:STANDARD) insertCombatSpear(event,item.get());
        });
        bus.addListener((RegisterPayloadHandlersEvent event)->event.registrar("1").playToServer(Jab.TYPE,StreamCodec.unit(Jab.INSTANCE),(request,context)->context.enqueueWork(()->{
            if(context.player() instanceof ServerPlayer player && PlayerGameplayPayloadEvent.allows(player,request)) jab(player,false);
        })));
    }
    public static void insertCombatSpear(BuildCreativeModeTabContentsEvent event,Item spear) {
        var anchor=new ItemStack(Items.WOODEN_AXE);
        for(var visibility:List.of(CreativeModeTab.TabVisibility.PARENT_TAB_ONLY,CreativeModeTab.TabVisibility.SEARCH_TAB_ONLY)) {
            var entries=visibility==CreativeModeTab.TabVisibility.PARENT_TAB_ONLY ? event.getParentEntries() : event.getSearchEntries();
            if(entries.contains(anchor)) event.insertBefore(anchor,new ItemStack(spear),visibility);
            else event.accept(spear,visibility);
        }
    }
    public enum Jab implements CustomPacketPayload {
        INSTANCE;
        static final Type<Jab> TYPE=new Type<>(id("spear_jab"));
        @Override public Type<Jab> type() { return TYPE; }
    }
    public static List<Entity> targets(LivingEntity wielder) {
        Vec3 eye=wielder.getEyePosition(), direction=wielder.getLookAngle();
        double reach=wielder instanceof Player player ? player.isCreative()?6.5:4.5 : 2.25;
        double minimum=wielder instanceof Player ? 2 : 1;
        Vec3 start=eye.add(direction.scale(minimum)), end=eye.add(direction.scale(reach));
        var wall=wielder.level().clip(new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,wielder));
        if(wall.getType()!=HitResult.Type.MISS) {
            end=wall.getLocation(); if(eye.distanceToSqr(end)<=minimum*minimum) return List.of();
        }
        var hits=new ArrayList<Entity>();
        for(var target:wielder.level().getEntities(wielder,new AABB(start,end).inflate(.125), entity->entity.isAlive() && entity.isPickable() && entity.isAttackable() && !entity.isSpectator() && !entity.isPassengerOfSameVehicle(wielder))) {
            if(wielder instanceof Player player && target instanceof Player other && !player.canHarmPlayer(other)) continue;
            var box=target.getBoundingBox().inflate(.125);
            if(box.contains(start) || box.clip(start,end).isPresent()) hits.add(target);
        }
        hits.sort(Comparator.comparingDouble(wielder::distanceToSqr));
        return hits;
    }
    public static boolean jab(ServerPlayer player) { return jab(player,true); }
    private static boolean jab(ServerPlayer player,boolean animateOwner) {
        var stack=player.getMainHandItem();
        if(!(stack.getItem() instanceof SpearItem spear) || !player.isAlive() || player.isSpectator() || player.isUsingItem() || ActionRestrictions.stunned(player) || player.getAttackStrengthScale(0)<1) return false;
        var targets=targets(player); player.resetAttackStrengthTicker();
        player.swing(InteractionHand.MAIN_HAND,animateOwner); SpearSounds.play(player,spear,"attack");
        boolean landed=false;
        for(var target:targets) {
            if(stack.isEmpty() || player.getMainHandItem()!=stack) break;
            landed |= strike(player,target,stack,(float)player.getAttributeValue(Attributes.ATTACK_DAMAGE),true,true,false);
        }
        if(landed) SpearSounds.play(player,spear,"hit");
        SpearEnchantments.afterJab(player,stack);
        return true;
    }
    private static Vec3 motion(Entity entity) {
        var source=!(entity instanceof Player) && entity.isPassenger()?entity.getRootVehicle():entity;
        return source.getKnownMovement().scale(20);
    }
    public static void endCharge(LivingEntity user) { if(user.hasData(CONTACTS)) user.removeData(CONTACTS); }
    public static void charge(LivingEntity user, ItemStack stack, SpearItem spear, int elapsed) {
        if(elapsed==0) endCharge(user);
        var material=spear.material(); int age=elapsed-material.delay;
        if(age<0 || age>material.damageTicks || !user.isAlive() || user.isSpectator() || ActionRestrictions.stunned(user)) return;
        Vec3 aim=user.getLookAngle(); double speed=motion(user).dot(aim), factor=user instanceof Player?1:.2;
        long now=user.level().getGameTime(); var contacts=user.getData(CONTACTS); contacts.values().removeIf(time->now-time>=10);
        boolean landed=false;
        for(var target:targets(user)) {
            if(stack.isEmpty() || user.getMainHandItem()!=stack) break;
            if(contacts.putIfAbsent(target.getId(),now)!=null) continue;
            double relative=Math.max(0,speed-motion(target).dot(aim));
            boolean damage=relative>=4.6*factor, push=age<=material.knockbackTicks && speed>=5.1*factor;
            boolean unseat=age<=material.dismountTicks && speed>=material.dismountSpeed*factor;
            if(damage || push || unseat) landed |= strike(user,target,stack,(float)(user.getAttributeValue(Attributes.ATTACK_DAMAGE)+Math.floor(relative*material.multiplier)),damage,push,unseat);
        }
        if(landed) { user.setData(LAST_HIT,now); SpearSounds.play(user,spear,"hit"); }
    }
    private static boolean strike(LivingEntity owner, Entity target, ItemStack stack, float base, boolean damage, boolean push, boolean unseat) {
        if(!(owner.level() instanceof ServerLevel level) || target.skipAttackInteraction(owner) || target.isInvulnerable()) return false;
        if(owner instanceof Player player && NeoForge.EVENT_BUS.post(new AttackEntityEvent(player,target)).isCanceled()) return false;
        var source=DamageHelper.source(level, owner instanceof Player ? DamageTypes.PLAYER_ATTACK : DamageTypes.MOB_ATTACK,
                null, owner, owner, owner.position());
        boolean hit=damage && CombatActions.hurt(target,source,EnchantmentHelper.modifyDamage(level,stack,target,source,base),stack);
        if(damage && !hit) return false;
        if(push && target instanceof LivingEntity living) {
            Vec3 direction=owner.getLookAngle(); living.knockback(.4+EnchantmentHelper.modifyKnockback(level,stack,target,source,0),-direction.x,-direction.z); living.hurtMarked=true;
        }
        if(unseat && target.isPassenger()) target.stopRiding();
        if(hit) {
            EnchantmentHelper.doPostAttackEffects(level,target,source); owner.setLastHurtMob(target);

            if(owner instanceof Player player) { player.awardStat(Stats.ITEM_USED.get(stack.getItem())); player.causeFoodExhaustion(.1f); }
            stack.hurtAndBreak(1,owner,EquipmentSlot.MAINHAND);
        }
        return hit || push || unseat;
    }
    private Spears() {}
}
