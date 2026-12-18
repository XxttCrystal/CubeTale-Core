package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageHelper;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.*;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugEntitySpells;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModDamageTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;

/** Real hurt and generic debug projectile collisions; no formal missile/fireball content is exercised. */
final class EntityRelationsSmoke {
    private Pig caster,ally,behind;
    private PlayerTeam team;
    private DebugEntitySpells.TestProjectile projectile;
    private float before;
    static void install(EntityAiSmokeClient h) { new EntityRelationsSmoke().build(h); }
    private void build(EntityAiSmokeClient h) {
        h.once("team rules", () -> {
            caster=h.pig(-2,1,false); ally=h.pig(0,1,false); behind=h.pig(3,1,false);
            h.check("same type alone not allied",!SpellRelations.isAlly(caster,ally),"");
            var scoreboard=caster.level().getScoreboard(); team=scoreboard.addPlayerTeam("entity_spell_test");
            scoreboard.addPlayerToTeam(caster.getScoreboardName(),team); scoreboard.addPlayerToTeam(ally.getScoreboardName(),team);
            team.setAllowFriendlyFire(false);
            h.check("team alliance symmetric",SpellRelations.isAlly(caster,ally)&&SpellRelations.isAlly(ally,caster),"");
            var source=DamageHelper.source(h.player().serverLevel(),ModDamageTypes.MAGIC,null,caster,caster,null);
            before=ally.getHealth(); ally.invulnerableTime=13;
            h.check("direct spell obeys friendly fire",!SpellDamage.hurt(ally,source,3)&&ally.getHealth()==before,ally.getHealth());
            h.check("protected hit preserves hurt frames",ally.invulnerableTime==13,ally.invulnerableTime);
            h.check("self damage policy preserved",SpellRelations.canDamage(caster,caster),"");
            team.setAllowFriendlyFire(true); ally.invulnerableTime=0;
            h.check("team friendly fire permits damage",SpellDamage.hurt(ally,source,1)&&ally.getHealth()<before,ally.getHealth());
            team.setAllowFriendlyFire(false); ally.setHealth(ally.getMaxHealth()); before=ally.getHealth();
            projectile=new DebugEntitySpells.TestProjectile(DebugEntitySpells.PROJECTILE.get(),caster.level());
            projectile.payload(3,ModDamageTypes.MAGIC,null).ignite(5).launch(caster,new Vec3(-1.5,-59.4,1),new Vec3(3,-59.4,1),1);
            h.player().serverLevel().addFreshEntity(projectile);
        });
        h.waitTicks(6);
        h.once("protected ally blocks projectile", () -> {
            h.check("projectile stopped at ally",projectile.isRemoved(),projectile.position());
            h.check("ally receives no damage or ignite",ally.getHealth()==before&&!ally.isOnFire(),ally.getHealth());
            h.check("entity behind ally is untouched",behind.getHealth()==behind.getMaxHealth(),behind.getHealth());
            var origin=SpellRelations.DamageOrigin.load(SpellRelations.DamageOrigin.capture(caster).save());
            h.check("offline saved origin protects team",!SpellRelations.canDamage(origin,null,ally),"");
            team.setAllowFriendlyFire(true);
            h.check("offline origin queries current friendly-fire rule",SpellRelations.canDamage(origin,null,ally),"");
            team.setAllowFriendlyFire(false);
            Wolf pet=EntityType.WOLF.create(caster.level()); pet.setTame(true,false); pet.setOwnerUUID(h.player().getUUID());
            Wolf sibling=EntityType.WOLF.create(caster.level()); sibling.setTame(true,false); sibling.setOwnerUUID(h.player().getUUID());
            h.check("owner and pet allied",SpellRelations.isAlly(pet,h.player())&&SpellRelations.isAlly(h.player(),pet),"");
            h.check("same owner protects siblings",SpellRelations.isAlly(pet,sibling)&&!SpellRelations.canDamage(pet,sibling),"");
            h.check("pet protects owner",!SpellRelations.canDamage(pet,h.player()),"");
            var scoreboard=caster.level().getScoreboard(); scoreboard.removePlayerTeam(team);
            caster.discard(); ally.discard(); behind.discard();
        });
    }
}
