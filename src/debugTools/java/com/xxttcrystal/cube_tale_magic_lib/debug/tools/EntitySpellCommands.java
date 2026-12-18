package com.xxttcrystal.cube_tale_magic_lib.debug.tools;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAi;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.SpellAiProfiles;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Dev-only configuration and decision inspection. Ordinary release mobs have no default binding. */
final class EntitySpellCommands {
    private EntitySpellCommands() {}
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ctml").requires(s->s.hasPermission(2))
            .then(Commands.literal("entity-spell").then(Commands.argument("entity",EntityArgument.entity())
                .then(Commands.literal("profile").then(Commands.argument("profile",ResourceLocationArgument.id())
                    .suggests((c,b)->SharedSuggestionProvider.suggestResource(SpellAiProfiles.snapshot().profiles().keySet(),b))
                    .executes(c->{
                        if (!(EntityArgument.getEntity(c,"entity") instanceof LivingEntity entity)) return 0;
                        SpellAi.setProfile(entity,ResourceLocationArgument.getId(c,"profile"));
                        c.getSource().sendSuccess(()->Component.literal("Entity spell profile: "+SpellAi.profileOverride(entity)),false); return 1;
                    })))
                .then(Commands.literal("clear").executes(c->{
                    if (!(EntityArgument.getEntity(c,"entity") instanceof LivingEntity entity)) return 0;
                    SpellAi.setProfile(entity,null); return 1;
                }))
                .then(Commands.literal("target").then(Commands.argument("target",EntityArgument.entity()).executes(c->{
                    if (!(EntityArgument.getEntity(c,"entity") instanceof Mob mob) || !(EntityArgument.getEntity(c,"target") instanceof LivingEntity target)) return 0;
                    mob.setTarget(target); return 1;
                })))
                .then(Commands.literal("inspect").executes(c->{
                    if (!(EntityArgument.getEntity(c,"entity") instanceof LivingEntity entity)) return 0;
                    var controller=SpellAi.controller(entity);
                    c.getSource().sendSuccess(()->Component.literal("profile="+controller.map(v->v.profileId().toString()).orElse("none")
                        +" action="+controller.flatMap(v->v.action())+" phase="+controller.map(v->v.phase()).orElse("idle")
                        +" movement="+controller.map(v->v.movementDetail()).orElse("hold")
                        +" attackCooldowns="+controller.map(v->v.attackCooldowns()).orElse(java.util.Map.of())+" mana="+Mana.get(entity)+"/"+Mana.max(entity)
                        +" enabled="+Mana.isEnabled(entity)+" cast="+SpellCaster.activeCast(entity).map(v->v.spell().id())
                        +" chain="+SpellCaster.chainStatus(entity)+" candidates="+controller.map(v->v.reasons().toString()).orElse("{}")),false);
                    return 1;
                })))));
    }
}
