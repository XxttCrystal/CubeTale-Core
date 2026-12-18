package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.xxttcrystal.cube_tale_magic_lib.api.combat.OffensiveSnapshot;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageHelper;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellDamage;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellWeaponHits;
import com.xxttcrystal.cube_tale_magic_lib.config.CombatConfig;
import com.xxttcrystal.cube_tale_magic_lib.effect.BaneCritical;
import com.xxttcrystal.cube_tale_magic_lib.effect.BleedingEffect;
import com.xxttcrystal.cube_tale_magic_lib.effect.ExtremeSlowness;
import com.xxttcrystal.cube_tale_magic_lib.item.Spears;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageClassification;
import com.xxttcrystal.cube_tale_magic_lib.api.weapon.SpearItem;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("cube_tale_magic_lib_smoke")
@PrefixGameTestTemplate(false)
public final class BaneCriticalGameTest {
    private static void value(LivingEntity entity, String attribute, double base) {
        entity.getAttribute(ModAttributes.get(attribute)).setBaseValue(base);
    }
    private static Cow cow(GameTestHelper test) {
        var target = test.spawn(EntityType.COW, new BlockPos(3, 2, 3));
        target.setNoAi(true); target.setNoGravity(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200); target.setHealth(200);
        return target;
    }
    private static void equip(LivingEntity wielder, ItemStack weapon, int rank) {
        weapon.enchant(wielder.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.BANE_OF_ARTHROPODS), rank);
        wielder.setItemInHand(InteractionHand.MAIN_HAND, weapon);
    }
    private static void strike(GameTestHelper test, LivingEntity wielder, LivingEntity target, int rank) {
        var weapon = new ItemStack(Items.IRON_SWORD);
        weapon.enchant(test.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.BANE_OF_ARTHROPODS), rank);
        SpellWeaponHits.hurt(test.getLevel(), wielder, target, weapon, target.position(), 10, OffensiveSnapshot.capture(wielder));
    }
    private static boolean hasShred(LivingEntity target) { return target.hasEffect(BaneCritical.DISMEMBERMENT); }
    private static void near(GameTestHelper test, String name, double actual, double expected) {
        test.assertTrue(Math.abs(actual - expected) < .001, name + ": " + actual + " expected " + expected);
    }
    @GameTest(template = "bane_arena")
    public static void weaponCriticals(GameTestHelper test) {
        var owner = test.makeMockPlayer(GameType.SURVIVAL);
        value(owner, "crit_chance", 1); value(owner, "crit_damage_multiplier", 1);
        var victim = cow(test);
        value(victim, "physical_damage_resistance", .20);
        strike(test, owner, victim, 5);
        near(test, "first hit uses 2 percent resistance", victim.getHealth(), 190.2);
        near(test, "resistance", ModAttributes.value(victim,"physical_damage_resistance"), .02);
        test.assertTrue(victim.getEffect(ExtremeSlowness.EFFECT).getDuration()==120 && victim.getEffect(BleedingEffect.EFFECT).getDuration()==300 && victim.getEffect(BleedingEffect.EFFECT).getAmplifier()==0,"V durations");
        var zero = cow(test); value(zero,"physical_damage_resistance",2); strike(test,owner,zero,1);
        test.assertTrue(zero.getHealth()==200 && hasShred(zero) && zero.getEffect(ExtremeSlowness.EFFECT).getDuration()==40 && zero.getEffect(BleedingEffect.EFFECT).getDuration()==60,"zero settled damage still procs I");
        var dodge = cow(test); value(dodge,"dodge_chance",1); strike(test,owner,dodge,5); test.assertFalse(hasShred(dodge),"dodge before crit");
        var immune = cow(test); ActionRestrictions.registerControlImmunity(entity -> entity.getTags().contains("bane_smoke_immune")); immune.addTag("bane_smoke_immune"); strike(test,owner,immune,1);
        test.assertTrue(!immune.hasEffect(ExtremeSlowness.EFFECT) && hasShred(immune) && immune.hasEffect(BleedingEffect.EFFECT),"control immunity only blocks slow");
        var decoy = cow(test); equip(owner,new ItemStack(Items.DIAMOND_SWORD),5);
        SpellWeaponHits.hurt(test.getLevel(),owner,decoy,new ItemStack(Items.IRON_SWORD),decoy.position(),5,OffensiveSnapshot.capture(owner));
        SpellDamage.hurt(decoy,DamageHelper.source(test.getLevel(),ModDamageTypes.PHYSICAL,null,owner,owner,owner.position()),5);
        var arrow=EntityType.ARROW.create(test.getLevel()); arrow.setOwner(owner); decoy.invulnerableTime=0;
        decoy.hurt(owner.damageSources().arrow(arrow,owner),5);
        test.assertFalse(hasShred(decoy),"separate unenchanted weapon, unarmed spell and arrow do not borrow main hand");
        var spider=test.spawn(EntityType.SPIDER,new BlockPos(8,2,8)); spider.setNoAi(true); owner.attack(spider);
        test.assertTrue(hasShred(spider),"player actual weapon and arthropod");
        var sweepMain=cow(test); var sweepSide=cow(test);
        owner.setPos(sweepMain.getX(),sweepMain.getY(),sweepMain.getZ()-1.5);
        sweepSide.setPos(sweepMain.getX()+.7,sweepMain.getY(),sweepMain.getZ());
        for(int tick=0;tick<24;tick++) owner.tick(); owner.setOnGround(true); owner.fallDistance=0;
        owner.attack(sweepMain); test.assertTrue(hasShred(sweepSide),"normal player sweep applies Bane to secondary victim");
        value(owner,"crit_chance",0); owner.fallDistance=2; owner.setOnGround(false); for(int tick=0;tick<24;tick++) owner.tick(); owner.fallDistance=2; owner.setOnGround(false);
        var jump=cow(test); owner.attack(jump); test.assertFalse(hasShred(jump),"vanilla jump with zero core crit");
        var zombie=test.spawn(EntityType.ZOMBIE,new BlockPos(6,2,6)); zombie.setNoAi(true); equip(zombie,new ItemStack(Items.IRON_SWORD),1); value(zombie,"crit_chance",1);
        var mobVictim=cow(test); zombie.doHurtTarget(mobVictim); test.assertTrue(hasShred(mobVictim),"mob melee");
        var spearman=new net.neoforged.neoforge.common.util.FakePlayer(test.getLevel(),new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"BaneProbe")) {
            { attackStrengthTicker=100; }
        }; var start=test.absolutePos(new BlockPos(10,2,2)); spearman.moveTo(start.getX()+.5,start.getY(),start.getZ()+.5,0,0);
        var spearTarget=cow(test); spearTarget.moveTo(spearman.getX(),spearman.getY(),spearman.getZ()+3.5); spearman.setXRot(8);
        equip(spearman,Spears.STANDARD.get(2).toStack(),1); value(spearman,"crit_chance",1); spearman.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(200);
        test.assertTrue(Spears.jab(spearman) && hasShred(spearTarget),"actual spear jab");
        var jab = spearTarget.getLastDamageSource();
        test.assertTrue(jab != null && jab.is(DamageTypes.PLAYER_ATTACK) && DamageClassification.isPhysicalDamage(jab),
                "Player spear must use a physical vanilla attack");
        var mobTarget = cow(test);
        zombie.moveTo(spearman.getX(), spearman.getY(), spearman.getZ());
        zombie.setXRot(20);
        zombie.setYRot(0);
        zombie.setDeltaMovement(0, 0, .4);
        mobTarget.moveTo(zombie.getX(), zombie.getY(), zombie.getZ() + 1.8);
        equip(zombie, Spears.STANDARD.get(2).toStack(), 1);
        var stack = zombie.getMainHandItem();
        Spears.charge(zombie, stack, (SpearItem) stack.getItem(), 12);
        var charge = mobTarget.getLastDamageSource();
        test.assertTrue(charge != null && charge.is(DamageTypes.MOB_ATTACK) && DamageClassification.isPhysicalDamage(charge),
                "Mob spear must use a physical vanilla attack");
        test.succeed();
    }
    @GameTest(template = "bane_arena")
    public static void timersAndLegacySave(GameTestHelper test) {
        var owner=test.makeMockPlayer(GameType.SURVIVAL); value(owner,"crit_chance",1);
        var target=cow(test); strike(test,owner,target,5);
        for(int tick=0;tick<230;tick++) target.tick();
        strike(test,owner,target,1);
        near(test,"weak cannot extend higher rank",target.getEffect(BaneCritical.DISMEMBERMENT).getDuration(),10);
        CompoundTag save=target.saveWithoutId(new CompoundTag()); var restored=cow(test); restored.load(save);
        for(int tick=0;tick<10;tick++) restored.tick();
        near(test,"only weak modifier after load and expiry",ModAttributes.value(restored,"physical_damage_resistance"),-.10);
        near(test,"weak independently counted",restored.getEffect(BaneCritical.DISMEMBERMENT).getDuration(),230);
        strike(test,owner,restored,1); near(test,"same rank refresh",restored.getEffect(BaneCritical.DISMEMBERMENT).getDuration(),240);
        strike(test,owner,restored,5); for(int tick=0;tick<240;tick++) restored.tick(); test.assertFalse(hasShred(restored),"no stale hidden interval");
        near(test,"natural expiry restores resistance",ModAttributes.value(restored,"physical_damage_resistance"),0);
        var bleed=cow(test); BleedingEffect.apply(bleed,owner,OffensiveSnapshot.capture(owner),60);
        for(int tick=0;tick<12;tick++) bleed.tick(); BleedingEffect.apply(bleed,owner,OffensiveSnapshot.capture(owner),300);
        CompoundTag old=bleed.saveWithoutId(new CompoundTag()); test.assertTrue(old.toString().contains("cube_magic_content:bleeding"),"legacy saved identity");
        var loaded=cow(test); loaded.load(old); var before=loaded.getHealth();
        for(int tick=0;tick<7;tick++) loaded.tick(); near(test,"no early pulse",loaded.getHealth(),before);
        loaded.tick(); near(test,"attribute snapshot and pulse persist after refresh and save",loaded.getHealth(),before-1); test.assertFalse(hasShred(loaded),"bleed cannot proc");
        loaded.addEffect(new MobEffectInstance(BleedingEffect.EFFECT,80,1)); BleedingEffect.apply(loaded,owner,OffensiveSnapshot.capture(owner),300);
        test.assertTrue(loaded.getEffect(BleedingEffect.EFFECT).getAmplifier()==1,"existing stronger bleed retained");
        var purge=cow(test); strike(test,owner,purge,5); purge.tick(); strike(test,owner,purge,1); purge.removeEffect(BaneCritical.DISMEMBERMENT);
        near(test,"dispel removes all ranks",ModAttributes.value(purge,"physical_damage_resistance"),0);
        test.succeed();
    }
    @GameTest(template = "bane_arena")
    public static void switches(GameTestHelper test) {
        var owner=test.makeMockPlayer(GameType.SURVIVAL); value(owner,"crit_chance",1);
        for(String key : java.util.List.of("enabled","extremeSlowness","bleeding","dismemberment")) {
            ModConfigSpec.BooleanValue flag=CombatConfig.SPEC.getValues().get("enchantments.baneOfArthropods."+key);
            var existing=cow(test); strike(test,owner,existing,1); flag.set(false);
            try {
                var target=cow(test); strike(test,owner,target,5);
                boolean enabled=!key.equals("enabled");
                test.assertTrue(target.hasEffect(ExtremeSlowness.EFFECT)==(enabled && !key.equals("extremeSlowness")) && target.hasEffect(BleedingEffect.EFFECT)==(enabled && !key.equals("bleeding")) && hasShred(target)==(enabled && !key.equals("dismemberment")),"isolated switch "+key);
                test.assertTrue(hasShred(existing) && existing.hasEffect(BleedingEffect.EFFECT) && existing.hasEffect(ExtremeSlowness.EFFECT),"no retroactive purge "+key);
                if(!enabled) {
                    var spider=test.spawn(EntityType.SPIDER,new BlockPos(9,2,9)); strike(test,owner,spider,1);
                    test.assertTrue(spider.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN) && !hasShred(spider),"original Bane unchanged with master off");
                }
            } finally {flag.set(true);}
        }
        test.assertTrue(!net.neoforged.fml.ModList.get().isLoaded("cube_magic_content"),"core without content");
        test.assertTrue(test.getLevel().registryAccess().registryOrThrow(Registries.MOB_EFFECT).get(ResourceLocation.parse("cube_magic_content:bleeding"))==BleedingEffect.EFFECT.get(),"legacy registry identity");
        test.succeed();
    }
}
