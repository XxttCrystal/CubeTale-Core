package com.xxttcrystal.cube_tale_magic_lib.spell.knowledge;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.event.SpellEvent;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

/**
 * The study tree from data packs ({@code cube_tale_magic_lib/spell_study} and {@code .../spell_study_page}), its
 * per-player state and the bookkeeping around it: starter spells on login, cast counts for the {@code cast_spell}
 * trigger, data sync on login / reload. Server and client copies are kept apart (single player shares one JVM).
 */
public final class SpellStudy {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new Gson();
    public static final String ENTRY_DIR = CubeTaleMagicLib.MOD_ID + "/spell_study";
    public static final String PAGE_DIR = CubeTaleMagicLib.MOD_ID + "/spell_study_page";

    /** Loaded study data: entries by spell, pages in display order. */
    public record Tree(Map<ResourceLocation, SpellStudyData.Entry> entries, List<SpellStudyData.Page> pages) {
        public static final Tree EMPTY = new Tree(Map.of(), List.of());

        public Optional<SpellStudyData.Entry> entry(ResourceLocation spell) { return Optional.ofNullable(entries.get(spell)); }

        /** Entries placed on a page, with their position there, sorted by x then y. */
        public List<Placed> onPage(ResourceLocation page) {
            List<Placed> placed = new ArrayList<>();
            for (SpellStudyData.Entry entry : entries.values())
                for (SpellStudyData.Placement placement : entry.placements())
                    if (placement.page().equals(page)) {
                        placed.add(new Placed(entry, placement.x(), placement.y()));
                        break;
                    }
            placed.sort(Comparator.comparingInt(Placed::x).thenComparingInt(Placed::y));
            return placed;
        }
    }

    /** An entry at its position on one page. */
    public record Placed(SpellStudyData.Entry entry, int x, int y) {
    }

    private static Tree server = Tree.EMPTY;
    private static Tree client = Tree.EMPTY;
    private static Map<ResourceLocation, SpellStudyData.Progress> clientProgress = Map.of();
    private static Map<ResourceLocation, SpellStudyData.Method> clientMethods = Map.of();

    private SpellStudy() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(SpellStudy::registerPayloads);
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> event.addListener(new Loader()));
        NeoForge.EVENT_BUS.addListener(SpellStudy::datapackSync);
        NeoForge.EVENT_BUS.addListener(SpellStudy::loggedIn);
        NeoForge.EVENT_BUS.addListener(SpellStudy::castEnded);
    }

    public static Tree server() { return server; }

    /** Client mirror of the tree, received on login and after /reload. */
    public static Tree client() { return client; }

    /** Side-appropriate tree for shared code. */
    public static Tree of(Player player) { return player.level().isClientSide ? client : server; }

    public static Map<ResourceLocation, SpellStudyData.Progress> clientProgress() { return clientProgress; }

    /** Public learning instructions received with the tree; independent of paid observatory reveals. */
    public static Map<ResourceLocation, SpellStudyData.Method> clientMethods() { return clientMethods; }

    // ---------------------------------------------------------------- per-player state (server)

    public enum State { LEARNED, AVAILABLE, LOCKED }

    public static boolean parentsLearned(Player player, SpellStudyData.Entry entry) {
        return entry.parents().stream().allMatch(parent -> SpellKnowledge.knows(player, parent));
    }

    @Nullable
    private static AdvancementHolder advancement(ServerPlayer player, SpellStudyData.Entry entry) {
        return entry.requirement().map(id -> player.server.getAdvancements().get(id)).orElse(null);
    }

    /** No requirement, or its advancement is done. A requirement naming a missing advancement never completes. */
    public static boolean requirementDone(ServerPlayer player, SpellStudyData.Entry entry) {
        if (entry.requirement().isEmpty()) return true;
        AdvancementHolder holder = advancement(player, entry);
        if (holder == null) {
            LOGGER.warn("Spell study entry {} names missing advancement {}", entry.spell(), entry.requirement().get());
            return false;
        }
        return player.getAdvancements().getOrStartProgress(holder).isDone();
    }

    /** Whether the lectern teaches this spell now: it has an entry, all parents are learned and the requirement is done. */
    public static boolean canLearn(ServerPlayer player, ResourceLocation spell) {
        return server.entry(spell).map(e -> parentsLearned(player, e) && requirementDone(player, e)).orElse(false);
    }

    public static State state(ServerPlayer player, SpellStudyData.Entry entry) {
        if (SpellKnowledge.knows(player, entry.spell())) return State.LEARNED;
        return parentsLearned(player, entry) && requirementDone(player, entry) ? State.AVAILABLE : State.LOCKED;
    }

    /** Conditions are shown when the entry has no reveal cost, was revealed, or the player is in creative. */
    public static boolean conditionsVisible(Player player, SpellStudyData.Entry entry) {
        return entry.revealCost().isEmpty() || SpellKnowledge.revealed(player, entry.spell())
                || player.getAbilities().instabuild;
    }

    public static SpellStudyData.Progress progress(ServerPlayer player, SpellStudyData.Entry entry) {
        boolean visible = conditionsVisible(player, entry);
        List<SpellStudyData.Criterion> criteria = new ArrayList<>();
        AdvancementHolder holder = advancement(player, entry);
        if (visible && holder != null) {
            var progress = player.getAdvancements().getOrStartProgress(holder);
            for (List<String> group : holder.value().requirements().requirements())
                for (String name : group) {
                    var criterion = progress.getCriterion(name);
                    criteria.add(new SpellStudyData.Criterion(name, criterion != null && criterion.isDone()));
                }
        }
        return new SpellStudyData.Progress(entry.spell(), requirementDone(player, entry), visible, criteria);
    }

    /** Sends the player's progress of every entry (observatory open, after learning or revealing). */
    public static void sendProgress(ServerPlayer player) {
        List<SpellStudyData.Progress> list = server.entries().values().stream().map(e -> progress(player, e)).toList();
        PacketDistributor.sendToPlayer(player, new ProgressPayload(list));
    }

    // ---------------------------------------------------------------- events

    private static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        // Starter spells, including ones added to the data after the player first joined.
        for (SpellStudyData.Entry entry : server.entries().values())
            if (entry.autoLearn()) SpellKnowledge.learn(player, entry.spell(), SpellKnowledge.LearnSource.STARTER);
        SpellKnowledge.markStarterGranted(player);
    }

    private static void castEnded(SpellEvent.End event) {
        var context = event.context();
        if (!(context.caster() instanceof ServerPlayer player) || context.resolveCount() <= 0) return;
        ResourceLocation id = context.spell().id();
        if (id == null || context.spell().characterSkill()) return;
        int count = SpellKnowledge.countCast(player, id);
        SpellStudyTriggers.CAST_SPELL.get().trigger(player, id, context.source(), count,
                SpellKnowledge.get(player).totalCasts());
    }

    private static void datapackSync(OnDatapackSyncEvent event) {
        event.getRelevantPlayers().forEach(player -> {
            Map<ResourceLocation, SpellStudyData.Method> methods = new LinkedHashMap<>();
            for (var entry : server.entries().values()) {
                var holder = advancement(player, entry);
                methods.put(entry.spell(), new SpellStudyData.Method(holder == null ? List.of()
                        : holder.value().requirements().requirements(), entry.requirement().isEmpty() || holder != null));
            }
            PacketDistributor.sendToPlayer(player, new DataPayload(List.copyOf(server.entries().values()), server.pages(), methods));
            sendProgress(player);
        });
    }

    // ---------------------------------------------------------------- loading

    private static final class Loader extends SimplePreparableReloadListener<Tree> {
        @Override
        protected Tree prepare(ResourceManager manager, ProfilerFiller profiler) {
            Map<ResourceLocation, JsonElement> entryJson = new HashMap<>(), pageJson = new HashMap<>();
            SimpleJsonResourceReloadListener.scanDirectory(manager, ENTRY_DIR, GSON, entryJson);
            SimpleJsonResourceReloadListener.scanDirectory(manager, PAGE_DIR, GSON, pageJson);
            Map<ResourceLocation, SpellStudyData.Entry> entries = new LinkedHashMap<>();
            entryJson.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(file ->
                    SpellStudyData.Entry.CODEC.parse(JsonOps.INSTANCE, file.getValue())
                            .resultOrPartial(error -> LOGGER.error("Bad spell study entry {}: {}", file.getKey(), error))
                            .ifPresent(entry -> {
                                if (entries.put(entry.spell(), entry) != null)
                                    LOGGER.warn("Spell {} has several study entries; {} wins", entry.spell(), file.getKey());
                            }));
            List<SpellStudyData.Page> pages = new ArrayList<>();
            pageJson.forEach((id, json) -> SpellStudyData.Page.Json.CODEC.parse(JsonOps.INSTANCE, json)
                    .resultOrPartial(error -> LOGGER.error("Bad spell study page {}: {}", id, error))
                    .ifPresent(page -> pages.add(new SpellStudyData.Page(id, page.title(), page.icon().spell(),
                            page.icon().item(), page.order()))));
            pages.sort(Comparator.comparingInt(SpellStudyData.Page::order).thenComparing(SpellStudyData.Page::id));
            return new Tree(Map.copyOf(entries), List.copyOf(pages));
        }

        @Override
        protected void apply(Tree tree, ResourceManager manager, ProfilerFiller profiler) {
            tree.entries().values().forEach(entry -> {
                if (!Spells.REGISTRY.containsKey(entry.spell()))
                    LOGGER.warn("Spell study entry for unregistered spell {}", entry.spell());
            });
            Map<ResourceLocation, SpellStudyData.Entry> visible = new LinkedHashMap<>();
            tree.entries().forEach((id, entry) -> { if (Spells.isPublic(id)) visible.put(id, entry); });
            server = new Tree(Map.copyOf(visible), tree.pages());
            LOGGER.info("Loaded {} spell study entries on {} pages", tree.entries().size(), tree.pages().size());
        }
    }

    // ---------------------------------------------------------------- network

    public record DataPayload(List<SpellStudyData.Entry> entries, List<SpellStudyData.Page> pages,
                              Map<ResourceLocation, SpellStudyData.Method> methods)
            implements CustomPacketPayload {
        public static final Type<DataPayload> TYPE = new Type<>(id("spell_study_data"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DataPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.fromCodecWithRegistries(SpellStudyData.Entry.CODEC.listOf()), DataPayload::entries,
                ByteBufCodecs.fromCodecWithRegistries(SpellStudyData.Page.CODEC.listOf()), DataPayload::pages,
                ByteBufCodecs.fromCodecWithRegistries(com.mojang.serialization.Codec.unboundedMap(
                        ResourceLocation.CODEC, SpellStudyData.Method.CODEC)), DataPayload::methods,
                DataPayload::new);

        public DataPayload {
            entries = List.copyOf(entries);
            pages = List.copyOf(pages);
            methods = Map.copyOf(methods);
        }

        public DataPayload(List<SpellStudyData.Entry> entries, List<SpellStudyData.Page> pages) {
            this(entries, pages, Map.of());
        }

        public Type<DataPayload> type() { return TYPE; }
    }

    public record ProgressPayload(List<SpellStudyData.Progress> progress) implements CustomPacketPayload {
        public static final Type<ProgressPayload> TYPE = new Type<>(id("spell_study_progress"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ProgressPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.fromCodecWithRegistries(SpellStudyData.Progress.CODEC.listOf()), ProgressPayload::progress,
                ProgressPayload::new);

        public Type<ProgressPayload> type() { return TYPE; }
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("2");
        registrar.playToClient(DataPayload.TYPE, DataPayload.CODEC, (payload, context) -> context.enqueueWork(() -> {
            Map<ResourceLocation, SpellStudyData.Entry> map = new LinkedHashMap<>();
            payload.entries().forEach(e -> map.put(e.spell(), e));
            client = new Tree(Map.copyOf(map), List.copyOf(payload.pages()));
            clientMethods = payload.methods();
            clientProgress = Map.of();
        }));
        registrar.playToClient(ProgressPayload.TYPE, ProgressPayload.CODEC, (payload, context) -> context.enqueueWork(() -> {
            Map<ResourceLocation, SpellStudyData.Progress> map = new HashMap<>();
            payload.progress().forEach(p -> map.put(p.spell(), p));
            clientProgress = Map.copyOf(map);
        }));
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path); }
}
