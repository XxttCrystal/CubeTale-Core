package com.xxttcrystal.cube_tale_magic_lib.spell.knowledge;

import com.xxttcrystal.cube_tale_magic_lib.api.player.PlayerGameplayPayloadEvent;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModBlocks;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Requests from the study screens. The server validates the placed block and its reach, or the handheld item in
 * the named hand, before applying a change. The creative study table only accepts its placed block.
 */
public final class StudyNetwork {
    private static final double REACH_SQR = 8 * 8;

    private StudyNetwork() {}

    public static void register(IEventBus modBus) { modBus.addListener(StudyNetwork::registerPayloads); }

    public enum StudyAction {
        LEARN, FORGET, LEARN_ALL, FORGET_ALL;
        static final StreamCodec<ByteBuf, StudyAction> CODEC = ByteBufCodecs.idMapper(i -> values()[i], StudyAction::ordinal);
    }

    public enum LoadoutAction {
        EQUIP, UNEQUIP, SELECT;
        static final StreamCodec<ByteBuf, LoadoutAction> CODEC = ByteBufCodecs.idMapper(i -> values()[i], LoadoutAction::ordinal);
    }

    /** Creative spell study screen. {@code spell} is ignored for the *_ALL actions. */
    public record StudyPayload(BlockPos pos, StudyAction action, Optional<ResourceLocation> spell) implements CustomPacketPayload {
        public static final Type<StudyPayload> TYPE = new Type<>(id("study_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StudyPayload> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, StudyPayload::pos, StudyAction.CODEC.cast(), StudyPayload::action,
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), StudyPayload::spell, StudyPayload::new);

        public Type<StudyPayload> type() { return TYPE; }
    }

    /** Magic mirror: put a learned spell into a slot, clear a slot, or select a slot. */
    public record LoadoutPayload(StudyAccess access, LoadoutAction action, int slot, Optional<ResourceLocation> spell)
            implements CustomPacketPayload {
        public static final Type<LoadoutPayload> TYPE = new Type<>(id("loadout_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LoadoutPayload> CODEC = StreamCodec.composite(
                StudyAccess.STREAM_CODEC, LoadoutPayload::access, LoadoutAction.CODEC.cast(), LoadoutPayload::action,
                ByteBufCodecs.VAR_INT, LoadoutPayload::slot, ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC),
                LoadoutPayload::spell, LoadoutPayload::new);

        public LoadoutPayload(BlockPos pos, LoadoutAction action, int slot, Optional<ResourceLocation> spell) {
            this(new StudyAccess.AtBlock(pos), action, slot, spell);
        }

        public Type<LoadoutPayload> type() { return TYPE; }
    }

    /** Magic mirror: select the casting level of a learned spell. */
    public record SetLevelPayload(StudyAccess access, ResourceLocation spell, int level) implements CustomPacketPayload {
        public static final Type<SetLevelPayload> TYPE = new Type<>(id("set_spell_level"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SetLevelPayload> CODEC = StreamCodec.composite(
                StudyAccess.STREAM_CODEC, SetLevelPayload::access, ResourceLocation.STREAM_CODEC, SetLevelPayload::spell,
                ByteBufCodecs.VAR_INT, SetLevelPayload::level, SetLevelPayload::new);

        public SetLevelPayload(BlockPos pos, ResourceLocation spell, int level) {
            this(new StudyAccess.AtBlock(pos), spell, level);
        }

        public Type<SetLevelPayload> type() { return TYPE; }
    }

    /** Observatory: pay a spell's reveal cost to see its study conditions for good. */
    public record RevealPayload(StudyAccess access, ResourceLocation spell) implements CustomPacketPayload {
        public static final Type<RevealPayload> TYPE = new Type<>(id("reveal_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RevealPayload> CODEC = StreamCodec.composite(
                StudyAccess.STREAM_CODEC, RevealPayload::access, ResourceLocation.STREAM_CODEC, RevealPayload::spell,
                RevealPayload::new);

        public RevealPayload(BlockPos pos, ResourceLocation spell) { this(new StudyAccess.AtBlock(pos), spell); }

        public Type<RevealPayload> type() { return TYPE; }
    }

    public static void send(CustomPacketPayload payload) { PacketDistributor.sendToServer(payload); }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(StudyPayload.TYPE, StudyPayload.CODEC, (p, c) -> c.enqueueWork(() -> handleStudy(p, c)));
        var registrar = event.registrar("2");
        registrar.playToServer(LoadoutPayload.TYPE, LoadoutPayload.CODEC, (p, c) -> c.enqueueWork(() -> handleLoadout(p, c)));
        registrar.playToServer(SetLevelPayload.TYPE, SetLevelPayload.CODEC, (p, c) -> c.enqueueWork(() -> {
            if (c.player() instanceof ServerPlayer player && PlayerGameplayPayloadEvent.allows(player, p)) apply(player, p);
        }));
        registrar.playToServer(RevealPayload.TYPE, RevealPayload.CODEC, (p, c) -> c.enqueueWork(() -> handleReveal(p, c)));
    }

    private static boolean near(ServerPlayer player, BlockPos pos, Block block) {
        return player.distanceToSqr(pos.getCenter()) <= REACH_SQR && player.level().getBlockState(pos).is(block);
    }

    private static boolean allowed(ServerPlayer player, StudyAccess access, Block block, Item handheld) {
        return switch (access) {
            case StudyAccess.AtBlock placed -> near(player, placed.pos(), block);
            case StudyAccess.Held held -> player.getItemInHand(held.hand()).is(handheld);
        };
    }

    private static void handleStudy(StudyPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player && PlayerGameplayPayloadEvent.allows(player, payload)) apply(player, payload);
    }

    /** Applies a study request after the same reach / block checks as the packet. Server side. */
    public static void apply(ServerPlayer player, StudyPayload payload) {
        if (!near(player, payload.pos(), ModBlocks.CREATIVE_SPELL_STUDY.get())) return;
        var source = SpellKnowledge.LearnSource.CREATIVE_STUDY;
        switch (payload.action()) {
            case LEARN -> payload.spell().filter(Spells.REGISTRY::containsKey).ifPresent(id ->
                    SpellKnowledge.learn(player, id, Spells.REGISTRY.get(id).properties().maxLevel(), source));
            case FORGET -> payload.spell().ifPresent(id -> SpellKnowledge.forget(player, id));
            case LEARN_ALL -> Spells.REGISTRY.keySet().forEach(id ->
                    SpellKnowledge.learn(player, id, Spells.REGISTRY.get(id).properties().maxLevel(), source));
            case FORGET_ALL -> Spells.REGISTRY.keySet().forEach(id -> SpellKnowledge.forget(player, id));
        }
    }

    private static void handleLoadout(LoadoutPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player && PlayerGameplayPayloadEvent.allows(player, payload)) apply(player, payload);
    }

    /** Applies a loadout request after validating its block or held item, just as the packet does. Server side. */
    public static void apply(ServerPlayer player, LoadoutPayload payload) {
        if (!allowed(player, payload.access(), ModBlocks.MAGIC_MIRROR.get(), ModItems.HANDHELD_MAGIC_MIRROR.get())) return;
        int count = SpellSlots.count(player);
        if (payload.slot() < 0 || payload.slot() >= count) return;
        switch (payload.action()) {
            case EQUIP -> payload.spell().filter(id -> Spells.REGISTRY.containsKey(id) && SpellKnowledge.knows(player, id))
                    .ifPresent(id -> {
                        // A spell sits in at most one slot: equipping it elsewhere moves it.
                        var slots = SpellSlots.get(player);
                        for (int i = 0; i < Math.max(count, slots.spells().size()); i++)
                            if (i != payload.slot() && slots.spell(i).filter(id::equals).isPresent())
                                SpellSlots.set(player, i, Optional.empty());
                        SpellSlots.set(player, payload.slot(), Optional.of(id));
                    });
            case UNEQUIP -> SpellSlots.set(player, payload.slot(), Optional.empty());
            case SELECT -> SpellSlots.select(player, payload.slot());
        }
    }

    /** Validates the mirror and its exact legal range; malformed requests never clamp into an accepted change. */
    public static void apply(ServerPlayer player, SetLevelPayload payload) {
        if (!allowed(player, payload.access(), ModBlocks.MAGIC_MIRROR.get(), ModItems.HANDHELD_MAGIC_MIRROR.get())) return;
        var spell = Spells.REGISTRY.get(payload.spell());
        if (spell == null || !SpellKnowledge.knows(player, payload.spell())) return;
        int minimum = spell.properties().level();
        int maximum = SpellKnowledge.maxUsableLevel(player, spell);
        if (payload.level() < minimum || payload.level() > maximum) {
            player.displayClientMessage(Component.translatable("spell.cube_tale_magic_lib.mirror.invalid_level", minimum, maximum)
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        SpellKnowledge.setLevel(player, payload.spell(), payload.level());
    }

    private static void handleReveal(RevealPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player && PlayerGameplayPayloadEvent.allows(player, payload)) apply(player, payload);
    }

    /** Applies a reveal request after validating its block or held item, just as the packet does. Server side. */
    public static void apply(ServerPlayer player, RevealPayload payload) {
        if (!allowed(player, payload.access(), ModBlocks.OBSERVATORY.get(), ModItems.HANDHELD_OBSERVATORY.get())) return;
        var entry = SpellStudy.server().entry(payload.spell()).orElse(null);
        if (entry == null || entry.revealCost().isEmpty() || SpellKnowledge.revealed(player, payload.spell())) return;
        var cost = entry.revealCost().get();
        if (!player.getAbilities().instabuild) {
            String missing = missing(player, cost);
            if (missing != null) {
                player.displayClientMessage(Component.translatable("spell.cube_tale_magic_lib.observatory.cannot_pay",
                        Component.translatable(missing)).withStyle(ChatFormatting.RED), true);
                return;
            }
            pay(player, cost);
        }
        SpellKnowledge.reveal(player, payload.spell());
        SpellStudy.sendProgress(player);
    }

    /** Language key of the first unmet part of a cost, or null when the player can pay it all. */
    private static String missing(ServerPlayer player, SpellStudyData.RevealCost cost) {
        if (player.experienceLevel < cost.experienceLevels()) return "spell.cube_tale_magic_lib.observatory.need.experience";
        if (Mana.get(player) + 1e-9 < cost.mana()) return "spell.cube_tale_magic_lib.observatory.need.mana";
        for (var item : cost.items())
            if (player.getInventory().countItem(item.item()) < item.count()) return "spell.cube_tale_magic_lib.observatory.need.items";
        return null;
    }

    private static void pay(ServerPlayer player, SpellStudyData.RevealCost cost) {
        if (cost.experienceLevels() > 0) player.giveExperienceLevels(-cost.experienceLevels());
        if (cost.mana() > 0) Mana.consume(player, cost.mana());
        var inventory = player.getInventory();
        for (var item : cost.items()) {
            int left = item.count();
            for (int i = 0; i < inventory.getContainerSize() && left > 0; i++) {
                var stack = inventory.getItem(i);
                if (!stack.is(item.item())) continue;
                int take = Math.min(left, stack.getCount());
                stack.shrink(take);
                left -= take;
            }
        }
        inventory.setChanged();
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path); }
}
