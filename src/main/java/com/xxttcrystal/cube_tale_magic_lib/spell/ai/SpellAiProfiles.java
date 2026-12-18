package com.xxttcrystal.cube_tale_magic_lib.spell.ai;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

/** Server data pack configuration. Reload publishes one immutable snapshot; the runtime observes its revision. */
public final class SpellAiProfiles {
    public static final String PROFILE_DIR = CubeTaleMagicLib.MOD_ID + "/spell_ai_profile";
    public static final String BINDING_DIR = CubeTaleMagicLib.MOD_ID + "/spell_ai_binding";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new Gson();
    private static final Map<ResourceLocation, SpellAiProfile> DEFAULT_PROFILES = new LinkedHashMap<>();
    private static final Map<ResourceLocation, SpellAiBinding> DEFAULT_BINDINGS = new LinkedHashMap<>();
    private static Map<ResourceLocation, SpellAiProfile> loadedProfiles = Map.of();
    private static Map<ResourceLocation, SpellAiBinding> loadedBindings = Map.of();
    private static volatile Snapshot current = new Snapshot(0, Map.of(), List.of());

    public record BindingEntry(ResourceLocation id, SpellAiBinding binding) {}
    public record Resolved(ResourceLocation id, SpellAiProfile profile) {}
    public record Snapshot(long revision, Map<ResourceLocation, SpellAiProfile> profiles, List<BindingEntry> bindings) {
        public Snapshot { profiles = Map.copyOf(profiles); bindings = List.copyOf(bindings); }
        public Optional<SpellAiProfile> get(ResourceLocation id) { return Optional.ofNullable(profiles.get(id)); }
        public Optional<Resolved> resolve(LivingEntity entity) {
            for (BindingEntry entry : bindings) {
                if (entry.binding().matches(entity)) {
                    var profile = profiles.get(entry.binding().profile());
                    if (profile != null) return Optional.of(new Resolved(entry.binding().profile(), profile));
                }
            }
            return Optional.empty();
        }
    }

    private SpellAiProfiles() {}
    public static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener((AddReloadListenerEvent event) -> event.addListener(new Loader()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> clearLoaded());
    }
    public static Snapshot snapshot() { return current; }
    public static long revision() { return current.revision(); }
    public static Optional<SpellAiProfile> get(ResourceLocation id) { return current.get(id); }
    public static Optional<Resolved> resolve(LivingEntity entity) { return current.resolve(entity); }

    /** Java defaults are overridden by a data pack entry with the same ID. Register during mod setup. */
    public static synchronized void registerDefaultProfile(ResourceLocation id, SpellAiProfile profile) {
        if (DEFAULT_PROFILES.putIfAbsent(Objects.requireNonNull(id), Objects.requireNonNull(profile)) != null)
            throw new IllegalArgumentException("duplicate Java spell AI profile " + id);
        publish(false);
    }
    public static synchronized void registerDefaultBinding(ResourceLocation id, SpellAiBinding binding) {
        if (DEFAULT_BINDINGS.putIfAbsent(Objects.requireNonNull(id), Objects.requireNonNull(binding)) != null)
            throw new IllegalArgumentException("duplicate Java spell AI binding " + id);
        publish(false);
    }

    private static synchronized void clearLoaded() {
        loadedProfiles = Map.of();
        loadedBindings = Map.of();
        publish(false);
    }

    private static synchronized void publish(boolean validate) {
        Map<ResourceLocation, SpellAiProfile> profiles = new LinkedHashMap<>(DEFAULT_PROFILES);
        profiles.putAll(loadedProfiles);
        if (validate) profiles.entrySet().removeIf(entry -> {
            String problem = validate(entry.getValue());
            if (problem != null) LOGGER.error("Invalid spell AI profile {} at {}/{}.json: {}", entry.getKey(), PROFILE_DIR, entry.getKey().getPath(), problem);
            return problem != null;
        });
        Map<ResourceLocation, SpellAiBinding> bindings = new LinkedHashMap<>(DEFAULT_BINDINGS);
        bindings.putAll(loadedBindings);
        var ordered = new ArrayList<BindingEntry>();
        bindings.forEach((id, binding) -> {
            String problem = !profiles.containsKey(binding.profile()) ? "unknown profile " + binding.profile() :
                    validate && binding.entityType().isPresent() && !BuiltInRegistries.ENTITY_TYPE.containsKey(binding.entityType().get())
                            ? "unknown entity type " + binding.entityType().get() : null;
            if (problem == null) ordered.add(new BindingEntry(id, binding));
            else if (validate) LOGGER.error("Invalid spell AI binding {} at {}/{}.json: {}", id, BINDING_DIR, id.getPath(), problem);
        });
        // Data pack bindings always precede Java defaults. Within each tier use priority, specificity and ID.
        ordered.sort(Comparator.<BindingEntry>comparingInt(entry -> loadedBindings.containsKey(entry.id()) ? 0 : 1)
                .thenComparing(Comparator.<BindingEntry>comparingInt(entry -> entry.binding().priority()).reversed())
                .thenComparingInt(entry -> entry.binding().entityType().isPresent() ? 0 : 1)
                .thenComparing(entry -> entry.id().toString()));
        current = new Snapshot(current.revision() + 1, profiles, ordered);
    }

    private static String validate(SpellAiProfile profile) {
        for (var behavior : profile.behaviors()) {
            if (behavior.spellId().isPresent() && !Spells.REGISTRY.containsKey(behavior.spellId().get()))
                return "behavior " + behavior.id() + " references unknown spell " + behavior.spellId().get();
            if (behavior.chainId().isPresent() && !Spells.CHAIN_REGISTRY.containsKey(behavior.chainId().get()))
                return "behavior " + behavior.id() + " references unknown chain " + behavior.chainId().get();
            if (behavior.action().orElse(null) instanceof com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiActions.Item item
                    && !MobRangedItems.contains(item.handler())) return "behavior " + behavior.id() + " references unknown handler " + item.handler();
        }
        return null;
    }

    private record Prepared(Map<ResourceLocation, SpellAiProfile> profiles, Map<ResourceLocation, SpellAiBinding> bindings) {}
    private static final class Loader extends SimplePreparableReloadListener<Prepared> {
        @Override protected Prepared prepare(ResourceManager manager, ProfilerFiller profiler) {
            return new Prepared(read(manager, PROFILE_DIR, SpellAiProfile.CODEC), read(manager, BINDING_DIR, SpellAiBinding.CODEC));
        }
        @Override protected void apply(Prepared data, ResourceManager manager, ProfilerFiller profiler) {
            synchronized (SpellAiProfiles.class) {
                loadedProfiles = data.profiles(); loadedBindings = data.bindings(); publish(true);
            }
            LOGGER.info("Loaded {} spell AI profiles and {} bindings, revision {}", current.profiles().size(), current.bindings().size(), current.revision());
        }
    }

    private static <T> Map<ResourceLocation, T> read(ResourceManager manager, String directory, Codec<T> codec) {
        var json = new LinkedHashMap<ResourceLocation, JsonElement>();
        SimpleJsonResourceReloadListener.scanDirectory(manager, directory, GSON, json);
        var valid = new LinkedHashMap<ResourceLocation, T>();
        json.forEach((id, value) -> {
            try {
                var result = codec.parse(JsonOps.INSTANCE, value);
                if (result.error().isPresent()) LOGGER.error("Invalid spell AI entry {} at {}/{}.json: {}", id, directory, id.getPath(), result.error().get().message());
                else result.result().ifPresent(parsed -> valid.put(id, parsed));
            } catch (RuntimeException error) {
                LOGGER.error("Invalid spell AI entry {} at {}/{}.json: {}", id, directory, id.getPath(), error.getMessage());
            }
        });
        return Map.copyOf(valid);
    }
}
