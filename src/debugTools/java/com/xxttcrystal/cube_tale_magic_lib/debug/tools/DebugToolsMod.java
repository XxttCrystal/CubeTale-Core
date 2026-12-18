package com.xxttcrystal.cube_tale_magic_lib.debug.tools;

import com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpellsMod;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * Debug mod: {@code /ctml} commands for mana, attributes, critical health, cooldowns, spell casting and dummies.
 * Requires permission level 2. Development only.
 */
@Mod(DebugToolsMod.ID)
public final class DebugToolsMod {
    public static final String ID = "cube_tale_magic_lib_debug_tools";

    public DebugToolsMod() {
        NeoForge.EVENT_BUS.addListener(DebugToolsMod::commands);
        NeoForge.EVENT_BUS.addListener(EntitySpellCommands::register);
    }

    private static final SuggestionProvider<CommandSourceStack> ATTRIBUTES = (context, builder) ->
            SharedSuggestionProvider.suggest(ModAttributes.all().keySet(), builder);
    private static final SuggestionProvider<CommandSourceStack> SPELLS = (context, builder) ->
            SharedSuggestionProvider.suggestResource(Spells.REGISTRY.keySet().stream().filter(Spells::isPublic), builder);
    private static final SuggestionProvider<CommandSourceStack> CHAINS = (context, builder) ->
            SharedSuggestionProvider.suggestResource(Spells.CHAIN_REGISTRY.keySet(), builder);

    private static void commands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("ctml").requires(source -> source.hasPermission(2))
                .then(Commands.literal("mana")
                        .then(Commands.literal("set").then(Commands.argument("value", DoubleArgumentType.doubleArg(0))
                                .executes(c -> mana(c, DoubleArgumentType.getDouble(c, "value")))))
                        .then(Commands.literal("fill").executes(c -> mana(c, Double.MAX_VALUE)))
                        .then(Commands.literal("empty").executes(c -> mana(c, 0))))
                .then(Commands.literal("attr")
                        .then(Commands.argument("name", StringArgumentType.word()).suggests(ATTRIBUTES)
                                .executes(DebugToolsMod::readAttribute)
                                .then(Commands.argument("value", DoubleArgumentType.doubleArg())
                                        .executes(DebugToolsMod::writeAttribute))))
                .then(Commands.literal("reset").executes(DebugToolsMod::reset))
                .then(Commands.literal("critical").then(Commands.argument("debt", DoubleArgumentType.doubleArg(0))
                        .executes(DebugToolsMod::critical)))
                .then(Commands.literal("cooldowns").then(Commands.literal("clear").executes(c -> {
                    SpellCaster.clearCooldowns(c.getSource().getPlayerOrException());
                    return ok(c, "Cooldowns cleared");
                })))
                .then(Commands.literal("cast")
                        .then(Commands.argument("spell", ResourceLocationArgument.id()).suggests(SPELLS).executes(DebugToolsMod::cast)))
                .then(Commands.literal("chain")
                        .then(Commands.argument("chain", ResourceLocationArgument.id()).suggests(CHAINS).executes(DebugToolsMod::chain)))
                .then(Commands.literal("slot")
                        .then(Commands.literal("set").then(Commands.argument("slot", IntegerArgumentType.integer(0, 255))
                                .then(Commands.argument("spell", ResourceLocationArgument.id()).suggests(SPELLS)
                                        .executes(DebugToolsMod::slotSet))))
                        .then(Commands.literal("clear").then(Commands.argument("slot", IntegerArgumentType.integer(0, 255))
                                .executes(c -> {
                                    SpellSlots.set(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "slot"), java.util.Optional.empty());
                                    return ok(c, "Slot cleared");
                                })))
                        .then(Commands.literal("fill").executes(DebugToolsMod::slotFill))
                        .then(Commands.literal("select").then(Commands.argument("slot", IntegerArgumentType.integer(0, 255))
                                .executes(c -> {
                                    SpellSlots.select(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "slot"));
                                    return ok(c, "Selected slot " + IntegerArgumentType.getInteger(c, "slot"));
                                }))))
                .then(Commands.literal("learn")
                        .then(Commands.literal("all").executes(c -> knowledge(c, true, null)))
                        .then(Commands.argument("spell", ResourceLocationArgument.id()).suggests(SPELLS)
                                .executes(c -> knowledge(c, true, ResourceLocationArgument.getId(c, "spell")))))
                .then(Commands.literal("forget")
                        .then(Commands.literal("all").executes(c -> knowledge(c, false, null)))
                        .then(Commands.argument("spell", ResourceLocationArgument.id()).suggests(SPELLS)
                                .executes(c -> knowledge(c, false, ResourceLocationArgument.getId(c, "spell")))))
                .then(Commands.literal("reveal")
                        .then(Commands.argument("spell", ResourceLocationArgument.id()).suggests(SPELLS).executes(c -> ok(c,
                                "Revealed: " + com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.reveal(
                                        c.getSource().getPlayerOrException(), ResourceLocationArgument.getId(c, "spell"))))))
                .then(Commands.literal("level")
                        .then(Commands.argument("spell", ResourceLocationArgument.id()).suggests(SPELLS)
                                .then(Commands.argument("level", IntegerArgumentType.integer(1)).executes(c -> ok(c, "Level now "
                                        + com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.setLevel(
                                        c.getSource().getPlayerOrException(), ResourceLocationArgument.getId(c, "spell"),
                                        IntegerArgumentType.getInteger(c, "level")))))))
                .then(Commands.literal("knowledge").executes(c -> ok(c, "Learned: "
                        + com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.get(c.getSource().getPlayerOrException()).learned())))
                .then(Commands.literal("items").executes(DebugToolsMod::items))
                .then(Commands.literal("release").executes(c -> ok(c, "Released: " + SpellCaster.release(c.getSource().getPlayerOrException()))))
                .then(Commands.literal("cancel").executes(c -> ok(c, "Cancelled: " + SpellCaster.cancel(c.getSource().getPlayerOrException()))))
                .then(Commands.literal("dummy")
                        .then(Commands.literal("hostile").executes(c -> dummy(c, true)))
                        .then(Commands.literal("passive").executes(c -> dummy(c, false))))
                .then(Commands.literal("wand").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    player.getInventory().add(DebugSpellsMod.WAND.get().getDefaultInstance());
                    return ok(c, "Debug wand given");
                })));
    }

    private static int mana(CommandContext<CommandSourceStack> c, double value) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        Mana.set(player, value);
        return ok(c, "Mana " + Mana.get(player) + "/" + Mana.max(player));
    }

    private static int readAttribute(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        String name = StringArgumentType.getString(c, "name");
        if (!ModAttributes.all().containsKey(name)) return fail(c, "Unknown attribute " + name);
        return ok(c, name + " = " + ModAttributes.value(c.getSource().getPlayerOrException(), name));
    }

    private static int writeAttribute(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        String name = StringArgumentType.getString(c, "name");
        if (!ModAttributes.all().containsKey(name)) return fail(c, "Unknown attribute " + name);
        ServerPlayer player = c.getSource().getPlayerOrException();
        player.getAttribute(ModAttributes.get(name)).setBaseValue(DoubleArgumentType.getDouble(c, "value"));
        return ok(c, name + " = " + ModAttributes.value(player, name));
    }

    private static int reset(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        for (var holder : ModAttributes.all().values()) {
            var instance = player.getAttribute(holder);
            if (instance != null) instance.setBaseValue(holder.value().getDefaultValue());
        }
        player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
        player.setHealth(20);
        player.setAbsorptionAmount(0);
        Mana.set(player, Mana.max(player));
        SpellCaster.cancel(player);
        SpellCaster.clearCooldowns(player);
        return ok(c, "Attributes, health, mana and spells reset");
    }

    /** Sets critical capacity to at least debt+2 and puts the player into the critical state with the given debt. */
    private static int critical(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        double debt = DoubleArgumentType.getDouble(c, "debt");
        var capacity = player.getAttribute(ModAttributes.get("critical_health"));
        if (capacity.getBaseValue() < debt + 2) capacity.setBaseValue(debt + 2);
        player.setHealth(0);
        if (debt > 0) {
            player.invulnerableTime = 0;
            player.hurt(player.damageSources().generic(), (float) debt);
        }
        return ok(c, "Critical: logical health " + Vitality.getLogicalHealth(player));
    }

    private static int cast(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(c, "spell");
        var holder = Spells.REGISTRY.getHolder(id);
        if (holder.isEmpty()) return fail(c, "Unknown spell " + id);
        var result = SpellCaster.cast(c.getSource().getPlayerOrException(), holder.get(), CastSource.PLAYER);
        return result.succeeded() ? ok(c, "Casting " + id) : fail(c, result.message().getString());
    }

    private static int chain(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(c, "chain");
        var holder = Spells.CHAIN_REGISTRY.getHolder(id);
        if (holder.isEmpty()) return fail(c, "Unknown chain " + id);
        var result = SpellCaster.castChain(c.getSource().getPlayerOrException(), holder.get(), CastSource.PLAYER);
        return result.succeeded() ? ok(c, "Chain " + id) : fail(c, result.message().getString());
    }

    /** Spawns a no-AI 200 HP dummy 5 blocks ahead of the player. */
    private static int dummy(CommandContext<CommandSourceStack> c, boolean hostile) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        var level = player.serverLevel();
        var dummy = hostile ? new Husk(EntityType.HUSK, level) : new Pig(EntityType.PIG, level);
        Vec3 look = player.getViewVector(1);
        Vec3 at = player.position().add(new Vec3(look.x, 0, look.z).normalize().scale(5));
        dummy.setNoAi(true);
        dummy.setPersistenceRequired();
        dummy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
        dummy.setHealth(200);
        dummy.moveTo(at.x, player.getY(), at.z, player.getYRot() + 180, 0);
        dummy.setCustomName(Component.literal(hostile ? "Hostile dummy" : "Passive dummy"));
        level.addFreshEntity(dummy);
        return ok(c, "Dummy spawned");
    }

    private static int slotSet(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(c, "spell");
        if (!Spells.REGISTRY.containsKey(id)) return fail(c, "Unknown spell " + id);
        SpellSlots.set(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "slot"), java.util.Optional.of(id));
        return ok(c, "Slot set to " + id);
    }

    /** Fills the current slots with registered spells in id order. */
    private static int knowledge(CommandContext<CommandSourceStack> c, boolean learn, ResourceLocation spell) throws CommandSyntaxException {
        var player = c.getSource().getPlayerOrException();
        var ids = spell == null ? java.util.List.copyOf(Spells.REGISTRY.keySet()) : java.util.List.of(spell);
        int changed = 0;
        for (ResourceLocation id : ids)
            if (learn ? com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.learn(player, id,
                    com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.LearnSource.COMMAND)
                    : com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.forget(player, id)) changed++;
        return ok(c, (learn ? "Learned " : "Forgot ") + changed + " spell(s)");
    }

    private static int slotFill(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        var player = c.getSource().getPlayerOrException();
        var ids = Spells.REGISTRY.keySet().stream().filter(Spells::isPublic).sorted(java.util.Comparator.comparing(ResourceLocation::toString)).toList();
        int count = SpellSlots.count(player);
        for (int i = 0; i < count; i++) SpellSlots.set(player, i, i < ids.size() ? java.util.Optional.of(ids.get(i)) : java.util.Optional.empty());
        return ok(c, "Filled " + Math.min(count, ids.size()) + " of " + count + " slots");
    }

    /** Gives a codex, a core and an enchanted core for every registered spell. */
    private static int items(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        var player = c.getSource().getPlayerOrException();
        Spells.REGISTRY.holders().forEach(holder -> {
            player.getInventory().add(ModItems.codex(holder));
            player.getInventory().add(ModItems.core(holder, false));
            player.getInventory().add(ModItems.core(holder, true));
        });
        return ok(c, "Spell items given");
    }

    private static int ok(CommandContext<CommandSourceStack> c, String message) {
        c.getSource().sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> c, String message) {
        c.getSource().sendFailure(Component.literal(message));
        return 0;
    }
}
