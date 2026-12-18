package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.*;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugEntitySpells;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugChargeSpells;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.spell.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.phys.Vec3;

/** Session ownership, fixed aim, non-player resources and waiting chain lifetime only. */
final class EntityPipelineSmoke {
    private Pig caster, target;
    private CastControl first, second;
    private Vec3 aim;
    private double mana;
    static void install(EntityAiSmokeClient h) { new EntityPipelineSmoke().build(h); }
    private void build(EntityAiSmokeClient h) {
        h.once("readiness no allocation", () -> {
            caster=h.pig(0.5,0.5,false); target=h.pig(0.5,5.5,false);
            h.check("nonplayer defaults free", !Mana.isEnabled(caster), "");
            var result=SpellCaster.readiness(caster,DebugEntitySpells.CHARGE,CastSource.MOB,CastOptions.DEFAULT.withLevel(3));
            h.check("readiness succeeds",result.succeeded(),result);
            h.check("readiness leaves caster attachment absent",!caster.hasData(SpellAttachments.CASTER),"");
            first=SpellCaster.castControlled(caster,DebugEntitySpells.ATTACK,CastSource.MOB,
                    CastOptions.DEFAULT.withTarget(SpellTarget.EntityTarget.of(target)).withFixedAim(true).withLevel(3));
            aim=SpellCaster.activeCast(caster).orElseThrow().aimPoint(16);
            target.teleportTo(5.5,-60,5.5);
            h.check("controlled cast starts",first.succeeded()&&first.isActive(caster),first);
        });
        h.waitTicks(3);
        h.once("snapshot aim", () -> {
            var c=SpellCaster.activeCast(caster).orElseThrow();
            h.check("aim stays at segment start",c.aimPoint(16).distanceTo(aim)<1e-6,c.aimPoint(16));
            h.check("explicit level retained",c.spellLevel()==3,c.spellLevel());
            h.check("fixed yaw agrees with locked aim",Math.abs(c.aimYaw())<0.001,c.aimYaw());
        });
        h.client("fixed marker on tracking client", () -> {
            var mc=net.minecraft.client.Minecraft.getInstance();
            var remote=mc.level.getEntity(caster.getId());
            var marker=com.xxttcrystal.cube_tale_magic_lib.client.spell.ClientSpellState.marker(remote);
            h.check("tracking client receives fixed world aim",marker.isPresent()&&marker.get().aimPoint().filter(p->p.distanceTo(aim)<1e-6).isPresent(),marker);
            h.check("tracking client receives fixed yaw",marker.isPresent()&&Math.abs(marker.get().aimYaw())<1e-6,marker);
        });
        h.shot("entity-ai-fixed-aim.png");
        h.once("session ownership", () -> {
            h.check("own token cancels",first.cancel(caster),"");
            second=SpellCaster.castControlled(caster,DebugEntitySpells.CHARGE,CastSource.MOB,CastOptions.DEFAULT);
            h.check("old token cannot cancel new cast",!first.cancel(caster)&&second.isActive(caster),"");
            h.check("old token cannot release new cast",!first.release(caster)&&second.isActive(caster),"");
            second.cancel(caster);
            Mana.setEnabled(caster,true); Mana.set(caster,0);
            h.check("enabled empty mana rejects",SpellCaster.castControlled(caster,DebugEntitySpells.HEAL,CastSource.MOB,
                    CastOptions.DEFAULT.withTarget(SpellTarget.EntityTarget.of(caster))).result().failure()==CastFailure.NOT_ENOUGH_MANA,"");
            Mana.set(caster,20); mana=Mana.get(caster);
            h.check("enabled nonplayer cast succeeds",SpellCaster.cast(caster,DebugEntitySpells.HEAL,CastSource.MOB,SpellTarget.EntityTarget.of(caster)).succeeded(),"");
            h.check("mana paid at resolve",Math.abs(Mana.get(caster)-(mana-4))<1e-6,Mana.get(caster));
            SpellCaster.clearCooldowns(caster);
            Mana.setEnabled(caster,false); mana=Mana.get(caster);
            SpellCaster.cast(caster,DebugEntitySpells.HEAL,CastSource.MOB,SpellTarget.EntityTarget.of(caster));
            h.check("cooldown-only cast does not spend",Mana.get(caster)==mana,Mana.get(caster));
            CompoundTag saved=new CompoundTag(); caster.saveWithoutId(saved);
            Pig restored=new Pig(net.minecraft.world.entity.EntityType.PIG,caster.level()); restored.load(saved);
            h.check("mana persists",Mana.get(restored)==Mana.get(caster),Mana.get(restored));
            h.check("cooldown persists",SpellCaster.cooldown(restored,DebugEntitySpells.HEAL)>0,SpellCaster.cooldown(restored,DebugEntitySpells.HEAL));
            SpellCaster.clearCooldowns(caster);
            first=SpellCaster.castChainControlled(caster,DebugEntitySpells.CHAIN,CastSource.MOB,CastOptions.DEFAULT.withLevel(4).withFixedAim(true).withTarget(SpellTarget.EntityTarget.of(target)));
        });
        h.client("mana synchronization boundary", () -> {
            var mc=net.minecraft.client.Minecraft.getInstance();
            var remote=mc.level.getEntity(caster.getId());
            h.check("nonplayer mana is server only",remote!=null&&!remote.hasData(Mana.CURRENT),remote);
            h.check("player receives own mana",mc.player.hasData(Mana.CURRENT),"");
        });
        h.waitTicks(4);
        h.once("chain waiting ownership", () -> {
            first.release(caster);
            h.check("waiting chain retains session",first.isActive(caster)&&!SpellCaster.isCasting(caster),SpellCaster.chainStatus(caster));
            CompoundTag saved=new CompoundTag(); caster.saveWithoutId(saved);
            Pig restored=new Pig(net.minecraft.world.entity.EntityType.PIG,caster.level()); restored.load(saved);
            h.check("nonplayer does not persist waiting chain",SpellCaster.chainStatus(restored).isEmpty(),SpellCaster.chainStatus(restored));
            target.teleportTo(7.5,-60,5.5);
        });
        h.waitTicks(3);
        h.once("chain segment aim refresh", () -> {
            var next=SpellCaster.castChainControlled(caster,DebugEntitySpells.CHAIN,CastSource.MOB,CastOptions.DEFAULT);
            var active=SpellCaster.activeCast(caster).orElseThrow();
            h.check("chain resamples target at next segment start",next.succeeded()&&active.aimPoint(16).distanceTo(target.getBoundingBox().getCenter())<1e-6,active.aimPoint(16));
            h.check("chain retains explicit cast level",active.spellLevel()==4,active.spellLevel());
            h.check("cancel token terminates whole chain",first.cancel(caster)&&SpellCaster.chainStatus(caster).isEmpty(),"");
            SpellCaster.clearCooldowns(caster);
            SpellCaster.cast(caster,DebugChargeSpells.ORB,CastSource.MOB);
            h.check("nonplayer spends stored charge",SpellCaster.charges(caster,DebugChargeSpells.ORB).current()==2,SpellCaster.charges(caster,DebugChargeSpells.ORB));
            h.check("AI readiness honors stored-charge interval",SpellCaster.readiness(caster,DebugChargeSpells.ORB,CastSource.MOB,CastOptions.DEFAULT).failure()==CastFailure.ON_COOLDOWN,"");
            caster.discard(); target.discard();
        });
    }
}
