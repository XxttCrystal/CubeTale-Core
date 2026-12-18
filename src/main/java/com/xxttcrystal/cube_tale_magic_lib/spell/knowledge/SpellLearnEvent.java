package com.xxttcrystal.cube_tale_magic_lib.spell.knowledge;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/** Posted on the game bus after a player learned a spell (server side). */
public class SpellLearnEvent extends Event {
    private final ServerPlayer player;
    private final ResourceLocation spell;
    private final SpellKnowledge.LearnSource source;

    public SpellLearnEvent(ServerPlayer player, ResourceLocation spell, SpellKnowledge.LearnSource source) {
        this.player = player;
        this.spell = spell;
        this.source = source;
    }

    public ServerPlayer player() { return player; }
    public ResourceLocation spell() { return spell; }
    public SpellKnowledge.LearnSource source() { return source; }
}
