package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.*;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.*;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugEntitySpells;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.*;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.event.SpellEvent;

/** Deterministic decisions through the real controller and the automatically installed Mob Goal. */
final class EntityRuntimeSmoke {
    private Pig caster,target,ally,goalCaster;
    private SpellAiController controller;
    private boolean drive;
    private int nextId;
    private double mana;
    private CastControl foreign;
    private CastControl unloading;
    private DebugEntitySpells.TestProjectile threat;
    private Vec3 old;
    static void install(EntityAiSmokeClient h) { new EntityRuntimeSmoke().build(h); }
    private static ResourceLocation id(String s) { return ResourceLocation.fromNamespaceAndPath("cube_tale_magic_lib_debug_spells",s); }
    private SpellAiProfile.Behavior attack(boolean interruptible) {
        return SpellAiBehaviors.attack(id("attack"),DebugEntitySpells.ATTACK.getId()).level(3).interruptible(interruptible).build();
    }
    private void profile(List<SpellAiProfile.Behavior> behaviors) {
        ResourceLocation id=id("smoke_"+nextId++);
        SpellAiProfiles.registerDefaultProfile(id,new SpellAiProfile(SpellAiProfile.ResourceMode.COOLDOWN_ONLY,5,24,behaviors));
        SpellAi.setProfile(caster,id); controller=SpellAi.controller(caster).orElseThrow(); drive=true;
    }
    private long count(String name) { return DebugEntitySpells.RESOLUTIONS.stream().filter(r -> r.caster().equals(caster.getUUID())&&r.spell().equals(name)).count(); }
    private void build(EntityAiSmokeClient h) {
        h.tickWith(() -> { if(drive&&caster!=null&&caster.isAlive()) SpellAi.tickExternal(caster); });
        h.once("conditions and profiles", () -> {
            caster=h.pig(0.5,1,false); target=h.pig(0.5,6,false); ally=h.pig(4,1,false);
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200); target.setHealth(200); caster.setTarget(target);
            SpellAi.useExternalAdapter(caster,true);
            var json=JsonParser.parseString("{\"type\":\"cube_tale_magic_lib:all\",\"conditions\":[{\"type\":\"cube_tale_magic_lib:health\",\"max\":1},{\"type\":\"cube_tale_magic_lib:not\",\"condition\":{\"type\":\"cube_tale_magic_lib:always\",\"value\":false}}]}");
            var parsed=SpellAiCondition.CODEC.parse(JsonOps.INSTANCE,json);
            h.check("registered recursive condition codec",parsed.result().isPresent()&&parsed.result().get().test(new SpellAiContext(caster,target,SpellAiContext.RecentEvents.NONE,SpellRelations::isAlly)),parsed);
            h.check("condition codec rejects unknown type",SpellAiCondition.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseString("{\"type\":\"missing:condition\"}")).error().isPresent(),"");
            h.check("data-pack profile loaded",SpellAiProfiles.get(id("entity_demo")).isPresent(),SpellAiProfiles.snapshot().profiles().keySet());
            h.check("data-pack binding loaded without ordinary mob opt-in",SpellAiProfiles.snapshot().bindings().stream().anyMatch(b->b.id().equals(id("entity_demo")))
                    &&SpellAiProfiles.resolve(caster).isEmpty(),SpellAiProfiles.snapshot().bindings());
            caster.setHealth(5);
            profile(List.of(attack(false),SpellAiBehaviors.buff(id("buff"),DebugEntitySpells.BUFF.getId()).priority(5).build(),
                    SpellAiBehaviors.selfHeal(id("self_heal"),DebugEntitySpells.HEAL.getId()).priority(10).build()));
        });
        h.waitTicks(1);
        h.once("highest priority", () -> {
            h.check("self healing wins over buff and attack",caster.getHealth()>5&&DebugEntitySpells.RESOLUTIONS.stream()
                    .filter(r->r.caster().equals(caster.getUUID())).findFirst().orElseThrow().spell().equals("entity_heal")&&count("entity_attack")==0,DebugEntitySpells.RESOLUTIONS);
            h.check("successful choice observed",count("entity_heal")==1,DebugEntitySpells.RESOLUTIONS);
            drive=false; SpellAi.stop(caster); caster.setHealth(20); SpellCaster.clearCooldowns(caster);
            var team=caster.level().getScoreboard().addPlayerTeam("entity_ai_allies");
            caster.level().getScoreboard().addPlayerToTeam(caster.getScoreboardName(),team);
            caster.level().getScoreboard().addPlayerToTeam(ally.getScoreboardName(),team); ally.setHealth(3);
            profile(List.of(SpellAiBehaviors.allyHeal(id("ally_heal"),DebugEntitySpells.HEAL.getId()).build()));
        });
        h.waitTicks(2);
        h.once("ally healing identity", () -> {
            h.check("lowest health ally receives healing",ally.getHealth()>3,ally.getHealth());
            h.check("healer does not heal enemy",target.getHealth()==200,target.getHealth());
            drive=false; SpellAi.stop(caster); SpellCaster.clearCooldowns(caster);
            caster.removeEffect(MobEffects.MOVEMENT_SPEED);
            profile(List.of(SpellAiBehaviors.buff(id("disabled"),DebugEntitySpells.BUFF.getId()).priority(100).weight(0).build(),
                    SpellAiBehaviors.defense(id("enabled"),DebugEntitySpells.DEFEND.getId()).condition(new SpellAiConditions.Always(true)).weight(1).build()));
        });
        h.waitTicks(2);
        h.once("weights", () -> {
            h.check("zero weight is disabled",!caster.hasEffect(MobEffects.MOVEMENT_SPEED),"");
            h.check("positive candidate selected",caster.hasEffect(MobEffects.DAMAGE_RESISTANCE),"");
            drive=false; SpellAi.stop(caster); SpellCaster.clearCooldowns(caster);
            DebugEntitySpells.RESOLUTIONS.clear();
            profile(List.of(SpellAiBehaviors.buff(id("combo"),DebugEntitySpells.CHARGE.getId()).chain(DebugEntitySpells.CHAIN.getId()).level(4).recastTicks(3).build()));
        });
        h.waitTicks(39);
        h.once("charge and chain", () -> {
            h.check("controller drives charge/manual/auto segments",count("entity_charge")==3,DebugEntitySpells.RESOLUTIONS);
            h.check("level retained across all chain segments",DebugEntitySpells.RESOLUTIONS.stream().allMatch(r->r.level()==4),DebugEntitySpells.RESOLUTIONS);
            h.check("chain cooldown prevents immediate restart",SpellCaster.chainCooldown(caster,DebugEntitySpells.CHAIN)>0,SpellCaster.chainCooldown(caster,DebugEntitySpells.CHAIN));
            drive=false; SpellAi.stop(caster); SpellCaster.clearCooldowns(caster); DebugEntitySpells.RESOLUTIONS.clear();
            profile(List.of(SpellAiBehaviors.buff(id("channel"),DebugEntitySpells.CHANNEL.getId()).channelTicks(7).build()));
        });
        h.waitTicks(10);
        h.once("bounded channel", () -> {
            h.check("channel resolves repeatedly",count("entity_channel")>=3,count("entity_channel"));
            h.check("channel ends at configured budget",!SpellCaster.isCasting(caster),SpellCaster.activeCast(caster));
            drive=false; SpellAi.stop(caster); SpellCaster.clearCooldowns(caster); DebugEntitySpells.RESOLUTIONS.clear();
            profile(List.of(attack(true),SpellAiBehaviors.defense(id("defense"),DebugEntitySpells.DEFEND.getId()).priority(10).canInterrupt(true).build()));
        });
        h.waitTicks(2);
        h.once("wake and preempt", () -> {
            h.check("attack initially chanting",SpellCaster.isCasting(caster),controller.reasons());
            caster.removeEffect(MobEffects.DAMAGE_RESISTANCE); caster.invulnerableTime=0; caster.hurt(caster.damageSources().generic(),1);
        });
        h.waitTicks(2);
        h.once("higher priority defense", () -> {
            h.check("damage wakes interrupting defense",caster.hasEffect(MobEffects.DAMAGE_RESISTANCE),controller.reasons());
            h.check("old attack never resolved",count("entity_attack")==0,count("entity_attack"));
            drive=false; SpellAi.stop(caster); SpellCaster.clearCooldowns(caster);
            foreign=SpellCaster.castControlled(caster,DebugEntitySpells.CHARGE,CastSource.COMMAND,CastOptions.DEFAULT);
            profile(List.of(SpellAiBehaviors.defense(id("foreign_guard"),DebugEntitySpells.DEFEND.getId()).condition(new SpellAiConditions.Always(true)).priority(100).canInterrupt(true).build()));
        });
        h.waitTicks(3);
        h.once("foreign cast ownership", () -> {
            h.check("AI leaves command-owned cast alive",foreign.isActive(caster),SpellCaster.activeCast(caster));
            drive=false; SpellAi.stop(caster);
            h.check("controller stop leaves command-owned cast alive",foreign.isActive(caster),""); foreign.cancel(caster);
            SpellCaster.clearCooldowns(caster); DebugEntitySpells.RESOLUTIONS.clear();
            profile(List.of(SpellAiBehaviors.buff(id("rejected"),DebugEntitySpells.BUFF.getId()).priority(100).build(),
                    SpellAiBehaviors.defense(id("fallback"),DebugEntitySpells.DEFEND.getId()).condition(new SpellAiConditions.Always(true)).build()));
            NeoForge.EVENT_BUS.addListener((SpellEvent.PreCast e) -> { if(e.context().caster()==caster&&e.context().spell()==DebugEntitySpells.BUFF.get()) e.setCanceled(true); });
        });
        h.waitTicks(2);
        h.once("failed candidates", () -> {
            h.check("rejected high priority falls back in same decision",count("entity_defend")==1&&count("entity_buff")==0,DebugEntitySpells.RESOLUTIONS);
            h.check("failure retained for diagnostics",controller.reasons().get(id("rejected")).contains("EVENT_CANCELLED"),controller.reasons());
            drive=false; SpellAi.stop(caster); SpellCaster.clearCooldowns(caster);
            old=caster.position(); profile(List.of(SpellAiBehaviors.rapidMovement(id("move"),DebugEntitySpells.STEP.getId()).build()));
        });
        h.waitTicks(2);
        h.once("spell movement", () -> {
            h.check("rapid movement casts configured spell",caster.position().distanceTo(old)>1&&count("entity_step")>0,caster.position());
            drive=false; SpellAi.stop(caster); SpellCaster.clearCooldowns(caster);
            h.check("unsafe ground movement rejected",SpellAiPositions.safe(caster,new Vec3(0,20,0)).isEmpty(),"");
            old=caster.position();
            profile(List.of(SpellAiBehaviors.dodge(id("dodge"),DebugEntitySpells.STEP.getId()).build()));
            threat=new DebugEntitySpells.TestProjectile(DebugEntitySpells.PROJECTILE.get(),caster.level());
            Vec3 start=old.add(0,0.4,7);
            threat.payload(1,com.xxttcrystal.cube_tale_magic_lib.registry.ModDamageTypes.MAGIC,null)
                    .launch(target,start,old.add(0,0.4,0),0.5);
            h.player().serverLevel().addFreshEntity(threat);
        });
        h.waitTicks(4);
        h.once("projectile response", () -> {
            h.check("predicted projectile wakes dodge spell",caster.position().distanceTo(old)>1,controller.reasons());
            h.check("dodge selected safe lateral point",Math.abs(caster.getX()-old.x)>1,caster.position());
            drive=false; SpellAi.stop(caster); threat.discard(); SpellCaster.clearCooldowns(caster);
            var override=SpellAi.profileOverride(caster).orElseThrow(); CompoundTag saved=new CompoundTag(); caster.saveWithoutId(saved);
            Pig restored=new Pig(net.minecraft.world.entity.EntityType.PIG,caster.level()); restored.load(saved);
            h.check("explicit profile override persists",SpellAi.profileOverride(restored).filter(override::equals).isPresent(),SpellAi.profileOverride(restored));
            goalCaster=h.pig(-4,1,true); goalCaster.goalSelector.removeAllGoals(g->true); goalCaster.targetSelector.removeAllGoals(g->true); goalCaster.setTarget(target);
            ResourceLocation profile=id("goal_smoke"); SpellAiProfiles.registerDefaultProfile(profile,new SpellAiProfile(SpellAiProfile.ResourceMode.MANA,5,24,
                    List.of(SpellAiBehaviors.attack(id("goal_attack"),DebugEntitySpells.ATTACK.getId()).level(3).distance(0,4).build())));
            SpellAi.setProfile(goalCaster,profile); mana=Mana.get(goalCaster);
        });
        h.waitTicks(75);
        h.once("automatic Goal", () -> {
            long hits=DebugEntitySpells.RESOLUTIONS.stream().filter(r->r.caster().equals(goalCaster.getUUID())&&r.spell().equals("entity_attack")).count();
            h.check("automatic Mob Goal casts without external ticking",hits>=1,SpellAi.controller(goalCaster).map(SpellAiController::reasons));
            h.check("Goal navigates into configured casting range",goalCaster.position().distanceTo(new Vec3(-4,-60,1))>1,goalCaster.position());
            h.check("Goal profile enables mana",Mana.isEnabled(goalCaster)&&Mana.get(goalCaster)<mana,Mana.get(goalCaster));
        });
        h.step("wait for owned cast", () -> SpellAi.controller(goalCaster).flatMap(SpellAiController::control).filter(c->c.isActive(goalCaster)).isPresent());
        h.once("profile replacement during active cast", () -> {
            var owned=SpellAi.controller(goalCaster).orElseThrow().control().orElseThrow();
            SpellAi.setProfile(goalCaster,id("missing_profile"));
            h.check("profile replacement cancels own runtime",!owned.isActive(goalCaster)&&!SpellCaster.isCasting(goalCaster)&&SpellAi.controller(goalCaster).isEmpty(),"");
            unloading=SpellCaster.castChainControlled(goalCaster,DebugEntitySpells.CHAIN,CastSource.MOB,CastOptions.DEFAULT);
            goalCaster.discard();
            h.check("removal cleans active chain session",!unloading.isActive(goalCaster)&&SpellCaster.chainStatus(goalCaster).isEmpty(),SpellCaster.chainStatus(goalCaster));
            caster.discard();target.discard();ally.discard();goalCaster.discard();
        });
    }
}
