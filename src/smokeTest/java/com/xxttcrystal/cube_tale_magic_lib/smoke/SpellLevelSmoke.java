package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellBookEditing;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.StudyNetwork;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** Integration checks run inside the existing learning smoke world, with its state restored afterwards. */
final class SpellLevelSmoke {
    interface Check { void accept(String name, boolean passed, Object detail); }

    static void run(ServerPlayer player, BlockPos mirror, BlockPos study, Check check) {
        var original = SpellKnowledge.get(player);
        var held = player.getMainHandItem();
        var offhand = player.getOffhandItem();
        double mana = Mana.get(player);
        var fire = DebugSpells.FIRE_BOLT;
        var id = fire.getId();
        try {
            player.setData(SpellKnowledge.ATTACHMENT, SpellKnowledge.EMPTY);
            player.setGameMode(GameType.SURVIVAL);
            SpellKnowledge.learn(player, id, 3, SpellKnowledge.LearnSource.API);
            check.accept("first learning takes the supplied level", SpellKnowledge.level(player, fire.get()) == 3
                    && SpellKnowledge.maxLearnedLevel(player, fire.get()) == 3, SpellKnowledge.get(player));
            SpellKnowledge.setLevel(player, id, 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.codex(fire, 5));
            player.getMainHandItem().use(player.level(), player, InteractionHand.MAIN_HAND);
            check.accept("higher book right click upgrades but preserves selected level", SpellKnowledge.maxLearnedLevel(player, fire.get()) == 5
                    && SpellKnowledge.level(player, fire.get()) == 2 && player.getMainHandItem().getCount() == 1, SpellKnowledge.get(player));
            player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.codex(fire, 1));
            player.getMainHandItem().use(player.level(), player, InteractionHand.MAIN_HAND);
            check.accept("lower book does not downgrade mastery or selection", SpellKnowledge.maxLearnedLevel(player, fire.get()) == 5
                    && SpellKnowledge.level(player, fire.get()) == 2, "");
            StudyNetwork.apply(player, new StudyNetwork.SetLevelPayload(mirror, id, 4));
            check.accept("mirror accepts learned level", SpellKnowledge.level(player, fire.get()) == 4, "");
            StudyNetwork.apply(player, new StudyNetwork.SetLevelPayload(mirror, id, 6));
            StudyNetwork.apply(player, new StudyNetwork.SetLevelPayload(mirror, id, 0));
            StudyNetwork.apply(player, new StudyNetwork.SetLevelPayload(mirror.offset(100, 0, 0), id, 1));
            check.accept("mirror rejects upper/lower bounds and wrong block", SpellKnowledge.level(player, fire.get()) == 4, "");
            SpellKnowledge.forget(player, id);
            check.accept("forgetting preserves mastery and rejects selection", SpellKnowledge.maxLearnedLevel(player, fire.get()) == 5
                    && SpellKnowledge.setLevel(player, id, 3) == -1, "");
            SpellKnowledge.learn(player, id, 1, SpellKnowledge.LearnSource.API);
            check.accept("relearning restores mastery and selection", SpellKnowledge.maxLearnedLevel(player, fire.get()) == 5
                    && SpellKnowledge.level(player, fire.get()) == 4, "");

            var encoded = SpellKnowledge.CODEC.encodeStart(JsonOps.INSTANCE, SpellKnowledge.get(player)).getOrThrow();
            var decoded = SpellKnowledge.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();
            check.accept("knowledge persistence round trip", decoded.equals(SpellKnowledge.get(player)), encoded);
            JsonObject legacy = encoded.deepCopy().getAsJsonObject();
            legacy.remove("max_levels");
            var migrated = SpellKnowledge.CODEC.parse(JsonOps.INSTANCE, legacy).getOrThrow();
            check.accept("legacy selected level migrates to learned cap", migrated.levels().get(id) == 4
                    && migrated.maxLevels().get(id) == 4, migrated);
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
            try {
                SpellKnowledge.STREAM_CODEC.encode(buffer, decoded);
                var synced = SpellKnowledge.STREAM_CODEC.decode(buffer);
                check.accept("knowledge wire carries both levels", synced.levels().equals(decoded.levels())
                        && synced.maxLevels().equals(decoded.maxLevels()), synced);
            } finally { buffer.release(); }
            var low = ModItems.core(fire, false, 2);
            var high = ModItems.core(fire, false, 5);
            check.accept("different core levels cannot stack", !ItemStack.isSameItemSameComponents(low, high), "");
            var oldBook = ModItems.codex(fire, 5);
            oldBook.remove(ModItems.SPELL_LEVEL.get());
            check.accept("legacy book reads minimum", ModItems.spellLevel(oldBook) == 1, oldBook);
            var ops = player.registryAccess().createSerializationContext(JsonOps.INSTANCE);
            var itemJson = ItemStack.CODEC.encodeStart(ops, high).getOrThrow();
            check.accept("core level persists on item", ModItems.spellLevel(ItemStack.CODEC.parse(ops, itemJson).getOrThrow()) == 5, itemJson);

            player.setData(SpellKnowledge.ATTACHMENT, SpellKnowledge.EMPTY);
            SpellKnowledge.learn(player, id, 2, SpellKnowledge.LearnSource.API);
            player.setGameMode(GameType.CREATIVE);
            SpellKnowledge.setLevel(player, id, 5);
            check.accept("creative chooses full level without granting mastery", SpellKnowledge.level(player, fire.get()) == 5
                    && SpellKnowledge.maxLearnedLevel(player, fire.get()) == 2, "");
            player.setGameMode(GameType.SURVIVAL);
            check.accept("survival constrains creative selection to genuine mastery", SpellKnowledge.level(player, fire.get()) == 2, "");
            StudyNetwork.apply(player, new StudyNetwork.SetLevelPayload(mirror, id, 3));
            check.accept("survival mirror rejects above learned cap", SpellKnowledge.level(player, fire.get()) == 2, "");
            var thunder = DebugSpells.THUNDER;
            player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.core(thunder, false, 3));
            Mana.set(player, Mana.max(player));
            player.getMainHandItem().use(player.level(), player, InteractionHand.MAIN_HAND);
            check.accept("unlearned core uses its own level", SpellCaster.activeCast(player).map(c -> c.spellLevel() == 3).orElse(false)
                    && !SpellKnowledge.knows(player, thunder.get()), "");
            SpellCaster.cancel(player);
            check.accept("cancelled leveled core is retained", player.getMainHandItem().getCount() == 1, "");
            SpellKnowledge.learn(player, thunder.getId(), 2, SpellKnowledge.LearnSource.API);
            player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.codex(thunder, 3));
            player.getMainHandItem().use(player.level(), player, InteractionHand.MAIN_HAND);
            check.accept("learned higher book bypasses unmet initial conditions", !com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellStudy.canLearn(player, thunder.getId())
                    && SpellKnowledge.maxLearnedLevel(player, thunder.get()) == 3 && SpellKnowledge.level(player, thunder.get()) == 2, "");
            SpellCaster.cast(player, thunder, CastSource.COMMAND);
            SpellKnowledge.setLevel(player, thunder.getId(), 3);
            check.accept("active cast freezes its selected level", SpellCaster.activeCast(player).map(c -> c.spellLevel() == 2).orElse(false), "");
            SpellCaster.cancel(player);
            player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.core(fire, true, 5));
            player.getMainHandItem().use(player.level(), player, InteractionHand.MAIN_HAND);
            check.accept("enchanted core upgrades to injected level, preserves selection", SpellKnowledge.maxLearnedLevel(player, fire.get()) == 5
                    && SpellKnowledge.level(player, fire.get()) == 2 && player.getMainHandItem().isEmpty(), SpellKnowledge.get(player));
            SpellKnowledge.setLevel(player, id, 2);

            player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.codex(fire, 3));
            int slot = player.getInventory().selected;
            var edit = new SpellBookEditing.Payload(slot, id, 3, 4);
            check.accept("survival cannot edit a book", !SpellBookEditing.apply(player, edit) && ModItems.spellLevel(player.getMainHandItem()) == 3, "");
            player.setGameMode(GameType.CREATIVE);
            SpellBookEditing.open(player, InteractionHand.MAIN_HAND, player.getMainHandItem());
            check.accept("creative edits held book only", SpellBookEditing.apply(player, edit)
                    && ModItems.spellLevel(player.getMainHandItem()) == 4 && SpellKnowledge.level(player, fire.get()) == 2, "");
            check.accept("stale edit rejected", !SpellBookEditing.apply(player, edit), "");
            check.accept("invalid book bounds rejected", !SpellBookEditing.apply(player, new SpellBookEditing.Payload(slot, id, 4, 0))
                    && !SpellBookEditing.apply(player, new SpellBookEditing.Payload(slot, id, 4, 6)), "");
            player.getMainHandItem().set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Another book"));
            check.accept("changed book components rejected", !SpellBookEditing.apply(player, new SpellBookEditing.Payload(slot, id, 4, 3)), "");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            check.accept("switched item rejected", !SpellBookEditing.apply(player, new SpellBookEditing.Payload(slot, id, 4, 3)), "");
            player.setItemInHand(InteractionHand.OFF_HAND, ModItems.codex(fire, 2));
            SpellBookEditing.open(player, InteractionHand.OFF_HAND, player.getOffhandItem());
            check.accept("offhand book edit supported", SpellBookEditing.apply(player, new SpellBookEditing.Payload(40, id, 2, 3))
                    && ModItems.spellLevel(player.getOffhandItem()) == 3, "");
            StudyNetwork.apply(player, new StudyNetwork.StudyPayload(study, StudyNetwork.StudyAction.LEARN_ALL, java.util.Optional.empty()));
            check.accept("creative study learns every spell at maximum", com.xxttcrystal.cube_tale_magic_lib.registry.Spells.REGISTRY.stream()
                    .allMatch(spell -> SpellKnowledge.maxLearnedLevel(player, spell) == spell.properties().maxLevel()), "");
        } finally {
            SpellCaster.cancel(player);
            SpellCaster.clearCooldowns(player);
            player.setGameMode(GameType.SURVIVAL);
            player.setData(SpellKnowledge.ATTACHMENT, original);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            player.setItemInHand(InteractionHand.OFF_HAND, offhand);
            Mana.set(player, mana);
        }
    }
}
