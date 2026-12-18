package com.xxttcrystal.cube_tale_magic_lib.spell.knowledge;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellProperties;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * What a player knows about spells: learned spells, spells whose study requirement was revealed at the observatory,
 * whether the starter spells were granted, selected and highest learned levels, and per-spell cast counts for the
 * {@code cast_spell} trigger. A spell without a selected level uses its lowest level ({@link SpellProperties#level()}).
 * Persisted, kept on death, synced only to the owning player. Creative players count as knowing every spell.
 * All changes happen on the server.
 */
public record SpellKnowledge(Set<ResourceLocation> learned, Set<ResourceLocation> revealed, boolean starterGranted,
                             Map<ResourceLocation, Integer> levels, Map<ResourceLocation, Integer> maxLevels,
                             Map<ResourceLocation, Integer> casts, int totalCasts) {
    public static final SpellKnowledge EMPTY = new SpellKnowledge(Set.of(), Set.of(), false, Map.of(), Map.of(), Map.of(), 0);
    private static final int MAX_SYNCED = 4096;

    public static final Codec<SpellKnowledge> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.listOf().<Set<ResourceLocation>>xmap(LinkedHashSet::new, List::copyOf)
                    .optionalFieldOf("learned", Set.of()).forGetter(SpellKnowledge::learned),
            ResourceLocation.CODEC.listOf().<Set<ResourceLocation>>xmap(LinkedHashSet::new, List::copyOf)
                    .optionalFieldOf("revealed", Set.of()).forGetter(SpellKnowledge::revealed),
            Codec.BOOL.optionalFieldOf("starter_granted", false).forGetter(SpellKnowledge::starterGranted),
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).optionalFieldOf("levels", Map.of())
                    .forGetter(SpellKnowledge::levels),
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).optionalFieldOf("max_levels")
                    .forGetter(knowledge -> Optional.of(knowledge.maxLevels)),
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).optionalFieldOf("casts", Map.of())
                    .forGetter(SpellKnowledge::casts),
            Codec.INT.optionalFieldOf("total_casts", 0).forGetter(SpellKnowledge::totalCasts)
    ).apply(instance, (learned, revealed, starter, levels, maxLevels, casts, totalCasts) ->
            // Before max_levels existed, levels was both a player's rank and their selected casting level.
            new SpellKnowledge(learned, revealed, starter, levels, maxLevels.orElse(levels), casts, totalCasts)));
    /** Cast counts are server-only bookkeeping and are not synced. */
    public static final StreamCodec<RegistryFriendlyByteBuf, SpellKnowledge> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_SYNCED))
                    .<Set<ResourceLocation>>map(LinkedHashSet::new, List::copyOf), SpellKnowledge::learned,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_SYNCED))
                    .<Set<ResourceLocation>>map(LinkedHashSet::new, List::copyOf), SpellKnowledge::revealed,
            ByteBufCodecs.BOOL, SpellKnowledge::starterGranted,
            ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.VAR_INT, MAX_SYNCED),
            SpellKnowledge::levels,
            ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.VAR_INT, MAX_SYNCED),
            SpellKnowledge::maxLevels,
            (learned, revealed, starter, levels, maxLevels) ->
                    new SpellKnowledge(learned, revealed, starter, levels, maxLevels, Map.of(), 0));

    private static final DeferredRegister<AttachmentType<?>> REGISTER = DeferredRegister.create(
            NeoForgeRegistries.Keys.ATTACHMENT_TYPES, CubeTaleMagicLib.MOD_ID);
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SpellKnowledge>> ATTACHMENT = REGISTER.register(
            "spell_knowledge", () -> AttachmentType.builder(() -> EMPTY).serialize(CODEC).copyOnDeath()
                    .sync((holder, to) -> holder == to, STREAM_CODEC).build());

    public SpellKnowledge {
        learned = Set.copyOf(learned);
        revealed = Set.copyOf(revealed);
        levels = Map.copyOf(levels);
        maxLevels = Map.copyOf(maxLevels);
        casts = Map.copyOf(casts);
    }

    /** Compatibility constructor for callers that supplied the old combined level record. */
    public SpellKnowledge(Set<ResourceLocation> learned, Set<ResourceLocation> revealed, boolean starterGranted,
                          Map<ResourceLocation, Integer> levels, Map<ResourceLocation, Integer> casts, int totalCasts) {
        this(learned, revealed, starterGranted, levels, levels, casts, totalCasts);
    }

    public static void register(IEventBus modBus) { REGISTER.register(modBus); }

    public static SpellKnowledge get(Player player) { return player.getData(ATTACHMENT); }

    /** Creative players know every spell; otherwise the learned set decides. Works on both sides. */
    public static boolean knows(Player player, ResourceLocation spell) {
        return Spells.isPublic(spell) && (player.getAbilities().instabuild || get(player).learned.contains(spell));
    }

    public static boolean knows(Player player, Spell spell) {
        ResourceLocation id = spell.id();
        return id != null && knows(player, id);
    }

    /** Learned spell ids in registry order, plus creative's "all"; only registered spells. */
    public static List<ResourceLocation> known(Player player) {
        return Spells.REGISTRY.keySet().stream().sorted().filter(id -> knows(player, id)).toList();
    }

    /** Teaches at the registered lowest level, preserving any previously learned higher level. Server side. */
    public static boolean learn(ServerPlayer player, ResourceLocation spell, LearnSource source) {
        Spell value = Spells.REGISTRY.get(spell);
        return value != null && learn(player, spell, value.properties().level(), source);
    }

    /**
     * Teaches a spell or raises its highest learned level without checking first-learning conditions. Callers such as
     * the golden lectern enforce those conditions only for a spell that has not been learned. New spells select the
     * supplied level; upgrades and relearning preserve the selected level. Levels are clamped to the registered range.
     * Returns true for first learning, relearning or a higher learned level; only first learning/relearning fires the
     * learn trigger and event. Server side.
     */
    public static boolean learn(ServerPlayer player, ResourceLocation spell, int level, LearnSource source) {
        Spell value = Spells.REGISTRY.get(spell);
        if (value == null || value.characterSkill()) return false;
        SpellProperties props = value.properties();
        int clamped = Math.max(props.level(), Math.min(props.maxLevel(), level));
        SpellKnowledge current = get(player);
        boolean wasLearned = current.learned.contains(spell);
        int previousMax = maxLearnedLevel(player, value);
        if (wasLearned && clamped <= previousMax) return false;
        Set<ResourceLocation> learned = new LinkedHashSet<>(current.learned);
        learned.add(spell);
        Map<ResourceLocation, Integer> levels = new HashMap<>(current.levels);
        Map<ResourceLocation, Integer> maxLevels = new HashMap<>(current.maxLevels);
        maxLevels.put(spell, Math.max(previousMax, clamped));
        int selected = previousMax == 0 ? clamped : level(player, value);
        if (selected == props.level()) levels.remove(spell);
        else levels.put(spell, selected);
        player.setData(ATTACHMENT, new SpellKnowledge(learned, current.revealed, current.starterGranted, levels, maxLevels,
                current.casts, current.totalCasts));
        if (!wasLearned) {
            SpellStudyTriggers.LEARN_SPELL.get().trigger(player, spell);
            NeoForge.EVENT_BUS.post(new SpellLearnEvent(player, spell, source));
        }
        return true;
    }

    /** Forgets a spell; equipped copies stay in the spell bar but are locked. Returns false when it was unknown. */
    public static boolean forget(ServerPlayer player, ResourceLocation spell) {
        SpellKnowledge current = get(player);
        if (!current.learned.contains(spell)) return false;
        Set<ResourceLocation> learned = new LinkedHashSet<>(current.learned);
        learned.remove(spell);
        Map<ResourceLocation, Integer> maxLevels = new HashMap<>(current.maxLevels);
        Spell value = Spells.REGISTRY.get(spell);
        if (value != null) maxLevels.putIfAbsent(spell, maxLearnedLevel(player, value));
        player.setData(ATTACHMENT, new SpellKnowledge(learned, current.revealed, current.starterGranted, current.levels,
                maxLevels, current.casts, current.totalCasts));
        return true;
    }

    /** Marks a spell's study requirement as revealed for good. */
    public static boolean reveal(ServerPlayer player, ResourceLocation spell) {
        SpellKnowledge current = get(player);
        if (current.revealed.contains(spell)) return false;
        Set<ResourceLocation> revealed = new LinkedHashSet<>(current.revealed);
        revealed.add(spell);
        player.setData(ATTACHMENT, new SpellKnowledge(current.learned, revealed, current.starterGranted, current.levels,
                current.maxLevels, current.casts, current.totalCasts));
        return true;
    }

    public static boolean revealed(Player player, ResourceLocation spell) { return get(player).revealed.contains(spell); }

    static void markStarterGranted(ServerPlayer player) {
        SpellKnowledge current = get(player);
        if (!current.starterGranted) player.setData(ATTACHMENT, new SpellKnowledge(current.learned, current.revealed,
                true, current.levels, current.maxLevels, current.casts, current.totalCasts));
    }

    /** Counts a completed player cast; returns the new count for this spell. */
    static int countCast(ServerPlayer player, ResourceLocation spell) {
        SpellKnowledge current = get(player);
        Map<ResourceLocation, Integer> casts = new HashMap<>(current.casts);
        int count = casts.merge(spell, 1, Integer::sum);
        player.setData(ATTACHMENT, new SpellKnowledge(current.learned, current.revealed, current.starterGranted, current.levels,
                current.maxLevels, casts, current.totalCasts + 1));
        return count;
    }

    /** Highest genuinely learned level, retained after forgetting; zero when there is no learning history. */
    public static int maxLearnedLevel(Player player, Spell spell) {
        ResourceLocation id = spell.id();
        if (id == null) return 0;
        SpellKnowledge current = get(player);
        Integer stored = current.maxLevels.get(id);
        if (stored == null && !current.learned.contains(id)) return 0;
        SpellProperties props = spell.properties();
        return stored == null ? props.level() : Math.max(props.level(), Math.min(props.maxLevel(), stored));
    }

    /** Creative may select any registered level without changing its genuine learning history. */
    public static int maxUsableLevel(Player player, Spell spell) {
        return player.getAbilities().instabuild ? spell.properties().maxLevel() : maxLearnedLevel(player, spell);
    }

    /** Selected casting level, bounded by the registered range and currently usable maximum. */
    public static int level(Player player, Spell spell) {
        SpellProperties props = spell.properties();
        ResourceLocation id = spell.id();
        Integer stored = id == null ? null : get(player).levels.get(id);
        return stored == null ? props.level() : Math.max(props.level(), Math.min(maxUsableLevel(player, spell), stored));
    }

    /**
     * Selects a casting level, clamped to the registered minimum and the player's usable maximum. Storing the lowest
     * level removes the entry. Returns the effective level, or -1 for an unregistered or unlearned spell. Server side.
     */
    public static int setLevel(ServerPlayer player, ResourceLocation spell, int level) {
        Spell value = Spells.REGISTRY.get(spell);
        if (value == null || !knows(player, spell)) return -1;
        SpellProperties props = value.properties();
        int clamped = Math.max(props.level(), Math.min(maxUsableLevel(player, value), level));
        SpellKnowledge current = get(player);
        Map<ResourceLocation, Integer> levels = new HashMap<>(current.levels);
        if (clamped == props.level()) levels.remove(spell);
        else levels.put(spell, clamped);
        player.setData(ATTACHMENT, new SpellKnowledge(current.learned, current.revealed, current.starterGranted, levels,
                current.maxLevels, current.casts, current.totalCasts));
        return clamped;
    }

    public int casts(@Nullable ResourceLocation spell) { return spell == null ? totalCasts : casts.getOrDefault(spell, 0); }

    /** Why a spell was learned; carried by {@link SpellLearnEvent}. */
    public enum LearnSource { STARTER, LECTERN, CREATIVE_STUDY, ENCHANTED_CORE, COMMAND, API, BOOK, CHARACTER }
}
