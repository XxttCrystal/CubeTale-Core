package com.xxttcrystal.cube_tale_magic_lib.spell.domain;

import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRelations.DamageOrigin;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellVolume;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.DomainContext;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.DomainPresentation;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.DomainVisual;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.DomainState;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.SpellDomainBehavior;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.SpellDomains;
import com.xxttcrystal.cube_tale_magic_lib.registry.DomainBehaviors;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/** Per-dimension authoritative areas and transient spatial/presentation/effect indexes. */
public final class DomainSavedData extends SavedData {
    public static final String DATA_NAME = CubeTaleMagicLib.MOD_ID + "_spell_domains";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Factory<DomainSavedData> FACTORY = new Factory<>(DomainSavedData::new, DomainSavedData::load);
    private static final String EFFECT_MARKER = CubeTaleMagicLib.MOD_ID + ":domain_effect_leases";
    private static final int LEASE_TICKS = 20;
    private static final int REFRESH_AT = 10;
    private static final long MAX_INDEXED_CHUNKS = 65_536;

    private final Map<UUID, Area> areas = new LinkedHashMap<>();
    private final List<CompoundTag> unresolved = new ArrayList<>();
    private final Map<Long, Set<UUID>> chunkAreas = new HashMap<>();
    private final Map<Long, Set<UUID>> centerAreas = new HashMap<>();
    private final Set<UUID> activeAreas = new HashSet<>();
    private final Map<UUID, Set<UUID>> followingAreas = new HashMap<>();
    private final Set<UUID> pendingFollowers = new HashSet<>();
    private final Set<Long> pendingCenterLoads = new HashSet<>();
    private final Set<Long> unloadingCenters = new HashSet<>();
    private final Map<Long, Set<UUID>> chunkViewers = new HashMap<>();
    private final Map<UUID, Set<Long>> watchedChunks = new HashMap<>();
    private final Map<EffectKey, Lease> managed = new HashMap<>();
    private final Set<UUID> pendingCleanup = new HashSet<>();
    private boolean discoverLoadedCenters = true;
    private boolean ticking;

    public static DomainSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    public static DomainSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        DomainSavedData result = new DomainSavedData();
        ListTag list = tag.getList("Areas", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag saved = list.getCompound(i);
            try {
                ResourceLocation behavior = ResourceLocation.parse(saved.getString("Behavior"));
                // Missing mods/entries must not silently destroy their persisted areas.
                if (!DomainBehaviors.REGISTRY.containsKey(behavior)) {
                    result.unresolved.add(saved.copy());
                    continue;
                }
                Area area = Area.load(saved, behavior);
                if (result.areas.containsKey(area.id)) throw new IllegalArgumentException("Duplicate area UUID " + area.id);
                result.index(area);
                result.areas.put(area.id, area);
                if (!area.state.withRemaining(area.remaining).save().equals(saved.getCompound("State")))
                    result.setDirty();
            } catch (RuntimeException exception) {
                result.unresolved.add(saved.copy());
                LOGGER.warn("Preserving an unreadable spell area for a later load: {}", exception.getMessage());
            }
        }
        return result;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        areas.values().forEach(area -> list.add(area.save()));
        unresolved.forEach(saved -> list.add(saved.copy()));
        tag.put("Areas", list);
        return tag;
    }

    public UUID spawn(ServerLevel level, Holder<SpellDomainBehavior> behavior, Vec3 anchor,
                      SpellVolume volume, int ticks, DamageOrigin origin, CompoundTag data, DomainVisual visual) {
        return spawn(level, behavior, anchor, volume, ticks, origin, data, visual,
                DomainState.fixed(0, volume.radius(), ticks));
    }

    public UUID spawn(ServerLevel level, Holder<SpellDomainBehavior> behavior, Vec3 anchor,
                      SpellVolume volume, int ticks, DamageOrigin origin, CompoundTag data, DomainVisual visual,
                      DomainState state) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(anchor, "anchor");
        Objects.requireNonNull(volume, "volume");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(visual, "visual");
        ResourceLocation behaviorId = DomainBehaviors.REGISTRY.getKey(Objects.requireNonNull(behavior, "behavior").value());
        if (behaviorId == null) throw new IllegalArgumentException("Area behavior must be registered");
        if (ticks <= 0) throw new IllegalArgumentException("Area duration must be positive");
        if (!Double.isFinite(anchor.x) || !Double.isFinite(anchor.y) || !Double.isFinite(anchor.z))
            throw new IllegalArgumentException("Area anchor must be finite");
        Area area = new Area(UUID.randomUUID(), behaviorId, anchor, volume, 0, ticks, origin, data.copy(), visual, state);
        if (!behavior.value().tickOnCreation()) area.skipTick = level.getGameTime();
        index(area);
        areas.put(area.id, area);
        area.active = loaded(level, area);
        if (area.active) activeAreas.add(area.id);
        setDirty();
        if (!hook(level, area, behavior.value()::onStart)) {
            end(level, area);
        } else if (area.active && areas.containsKey(area.id)) {
            sendToExistingViewers(level, area);
        }
        return area.id;
    }

    public boolean cancel(ServerLevel level, UUID id) {
        Area area = areas.get(id);
        if (area == null) return false;
        end(level, area);
        if (!ticking) reconcile(level);
        return true;
    }

    public List<SpellDomains.View> views() {
        return areas.values().stream().map(area -> new SpellDomains.View(area.id, area.anchor, area.volume,
                area.age, area.remaining, area.visual, !area.active)).toList();
    }

    public boolean anyActive(ServerLevel level, Holder<SpellDomainBehavior> behavior,
                             Predicate<DomainContext> predicate) {
        ResourceLocation behaviorId = DomainBehaviors.REGISTRY.getKey(Objects.requireNonNull(behavior, "behavior").value());
        Objects.requireNonNull(predicate, "predicate");
        for (UUID id : Set.copyOf(activeAreas)) {
            Area area = areas.get(id);
            if (area != null && area.active && area.behavior.equals(behaviorId) && loaded(level, area)
                    && predicate.test(new Context(level, area))) return true;
        }
        return false;
    }

    public void tick(ServerLevel level) {
        if (!pendingCleanup.isEmpty()) {
            for (UUID id : Set.copyOf(pendingCleanup)) {
                Entity entity = level.getEntity(id);
                if (entity instanceof LivingEntity living) cleanupResidual(living);
                pendingCleanup.remove(id);
            }
        }
        ticking = true;
        try {
            // A following caster can rejoin away from a paused area's old center. Resolve only those joins;
            // ordinary paused areas still do not require per-tick polling or forced chunk tickets.
            for (UUID follower : Set.copyOf(pendingFollowers)) {
                pendingFollowers.remove(follower);
                for (UUID id : Set.copyOf(followingAreas.getOrDefault(follower, Set.of()))) {
                    Area area = areas.get(id);
                    if (area == null || !area.follow(level)) continue;
                    relocate(area);
                    setDirty();
                    if (area.active) refreshViewers(level, area);
                    else if (loaded(level, area)) pendingCenterLoads.add(area.centerChunk);
                }
            }
            // SavedData may be read after some center chunks have already fired their load events.
            // Discover those once; ordinary ticks never walk all paused, persisted areas.
            if (discoverLoadedCenters) {
                discoverLoadedCenters = false;
                for (Area area : areas.values()) if (area.follow(level)) relocate(area);
                for (long center : centerAreas.keySet())
                    if (!unloadingCenters.contains(center) && loaded(level, center)) pendingCenterLoads.add(center);
            }
            for (long center : Set.copyOf(pendingCenterLoads)) {
                if (!loaded(level, center)) continue;
                pendingCenterLoads.remove(center);
                for (UUID id : Set.copyOf(centerAreas.getOrDefault(center, Set.of()))) {
                    Area area = areas.get(id);
                    if (area == null || area.active) continue;
                    area.active = true;
                    activeAreas.add(id);
                    SpellDomainBehavior behavior = DomainBehaviors.REGISTRY.get(area.behavior);
                    if (behavior == null || !hook(level, area, behavior::onResume)) { end(level, area); continue; }
                    if (areas.containsKey(id)) sendToExistingViewers(level, area);
                }
            }
            for (UUID id : Set.copyOf(activeAreas)) {
                Area area = areas.get(id);
                if (area == null || !area.active) { activeAreas.remove(id); continue; }
                SpellDomainBehavior behavior = DomainBehaviors.REGISTRY.get(area.behavior);
                if (behavior == null) { end(level, area); continue; }
                boolean moved = area.follow(level);
                // Coverage can enter a neighboring chunk before the center crosses its boundary.
                if (moved) relocate(area);
                // Resolve a live follower before checking the old center's availability.
                if (!loaded(level, area)) { pause(level, area); continue; }
                if (moved) {
                    // A following domain has no entity on the client. Publish its new anchor and
                    // all state fields whenever the caster moves so rendering remains authoritative.
                    refreshViewers(level, area);
                }
                if (area.skipTick == level.getGameTime()) continue;
                area.effects.clear();
                area.acceptingEffects = true;
                boolean successful;
                try { successful = hook(level, area, behavior::onTick); }
                finally { area.acceptingEffects = false; }
                if (!successful) { end(level, area); continue; }
                if (!areas.containsKey(area.id)) continue;
                area.age++;
                area.remaining--;
                setDirty();
                if (area.remaining <= 0) end(level, area);
            }
        } finally {
            ticking = false;
            reconcile(level);
        }
    }

    private boolean loaded(ServerLevel level, Area area) {
        return !unloadingCenters.contains(area.centerChunk) && loaded(level, area.centerChunk);
    }

    private static boolean loaded(ServerLevel level, long chunk) {
        ChunkPos pos = new ChunkPos(chunk);
        return level.getChunkSource().getChunkNow(pos.x, pos.z) != null;
    }

    /** Load events can precede FULL promotion: activation only happens from the next level post tick. */
    public void chunkLoaded(ChunkPos chunk) {
        long key = chunk.toLong();
        unloadingCenters.remove(key);
        if (centerAreas.containsKey(key)) pendingCenterLoads.add(key);
    }

    /**
     * A holder may become accessible again without a physical chunk load: vanilla can reclaim it
     * from pendingUnloads. Ticket promotion is therefore another deferred activation signal.
     */
    public void chunkTicketChanged(ChunkPos chunk, boolean fullRequested) {
        if (fullRequested) chunkLoaded(chunk);
        else pendingCenterLoads.remove(chunk.toLong());
    }

    /** Unload is authoritative even while getChunkNow still exposes the outgoing chunk. */
    public void chunkUnloaded(ServerLevel level, ChunkPos chunk) {
        long key = chunk.toLong();
        if (!centerAreas.containsKey(key)) return;
        unloadingCenters.add(key);
        pendingCenterLoads.remove(key);
        for (UUID id : Set.copyOf(centerAreas.getOrDefault(key, Set.of()))) {
            Area area = areas.get(id);
            if (area == null || !area.active) continue;
            if (area.follow(level)) {
                relocate(area);
                if (loaded(level, area)) {
                    refreshViewers(level, area);
                    setDirty();
                    continue;
                }
            }
            pause(level, area);
        }
        reconcile(level);
    }

    private void pause(ServerLevel level, Area area) {
        area.active = false;
        area.acceptingEffects = false;
        activeAreas.remove(area.id);
        area.effects.clear();
        SpellDomainBehavior behavior = DomainBehaviors.REGISTRY.get(area.behavior);
        if (behavior != null && !hook(level, area, behavior::onPause)) { end(level, area); return; }
        removeFromViewers(level, area);
        setDirty();
    }

    private boolean hook(ServerLevel level, Area area, Consumer<DomainContext> callback) {
        try {
            callback.accept(new Context(level, area));
            return true;
        } catch (RuntimeException exception) {
            LOGGER.error("Spell area {} behavior {} failed; ending the area", area.id, area.behavior, exception);
            return false;
        }
    }

    private void end(ServerLevel level, Area area) {
        if (areas.remove(area.id) == null) return;
        activeAreas.remove(area.id);
        area.active = false;
        area.effects.clear();
        area.acceptingEffects = false;
        UUID follower = area.state.followingCaster();
        if (follower != null) {
            Set<UUID> ids = followingAreas.get(follower);
            if (ids != null && ids.remove(area.id) && ids.isEmpty()) followingAreas.remove(follower);
        }
        for (long chunk : area.chunks) {
            Set<UUID> ids = chunkAreas.get(chunk);
            if (ids != null && ids.remove(area.id) && ids.isEmpty()) chunkAreas.remove(chunk);
        }
        Set<UUID> centers = centerAreas.get(area.centerChunk);
        if (centers != null && centers.remove(area.id) && centers.isEmpty()) {
            centerAreas.remove(area.centerChunk);
            pendingCenterLoads.remove(area.centerChunk);
            unloadingCenters.remove(area.centerChunk);
        }
        SpellDomainBehavior behavior = DomainBehaviors.REGISTRY.get(area.behavior);
        if (behavior != null) hook(level, area, behavior::onEnd);
        removeFromViewers(level, area);
        setDirty();
    }

    /** Index only horizontal coverage; entity queries and client culling retain the actual height/shape. */
    private void index(Area area) {
        AABB bounds = area.volume.bounds(area.anchor);
        int minX = Mth.floor(bounds.minX) >> 4, maxX = Mth.floor(bounds.maxX) >> 4;
        int minZ = Mth.floor(bounds.minZ) >> 4, maxZ = Mth.floor(bounds.maxZ) >> 4;
        long count = ((long) maxX - minX + 1) * ((long) maxZ - minZ + 1);
        if (count <= 0 || count > MAX_INDEXED_CHUNKS)
            throw new IllegalArgumentException("Area must cover at most " + MAX_INDEXED_CHUNKS + " chunks");
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
            long key = ChunkPos.asLong(x, z);
            area.chunks.add(key);
            chunkAreas.computeIfAbsent(key, ignored -> new HashSet<>()).add(area.id);
        }
        centerAreas.computeIfAbsent(area.centerChunk, ignored -> new HashSet<>()).add(area.id);
        if (area.state.followingCaster() != null)
            followingAreas.computeIfAbsent(area.state.followingCaster(), ignored -> new HashSet<>()).add(area.id);
    }

    /** Rebuilds coverage when a following area's center or edges move across chunk boundaries. */
    private void relocate(Area area) {
        long nextCenter = ChunkPos.asLong(Mth.floor(area.anchor.x) >> 4, Mth.floor(area.anchor.z) >> 4);
        for (long chunk : area.chunks) {
            Set<UUID> ids = chunkAreas.get(chunk);
            if (ids != null && ids.remove(area.id) && ids.isEmpty()) chunkAreas.remove(chunk);
        }
        Set<UUID> centers = centerAreas.get(area.centerChunk);
        if (centers != null && centers.remove(area.id) && centers.isEmpty()) {
            centerAreas.remove(area.centerChunk);
            if (nextCenter != area.centerChunk) {
                pendingCenterLoads.remove(area.centerChunk);
                unloadingCenters.remove(area.centerChunk);
            }
        }
        area.chunks.clear();
        area.centerChunk = nextCenter;
        index(area);
    }

    public void watch(ServerLevel level, ServerPlayer viewer, ChunkPos chunk) {
        // Sent also proves visibility after FULL promotion, including a reclaimed existing holder.
        chunkLoaded(chunk);
        long key = chunk.toLong();
        watchedChunks.computeIfAbsent(viewer.getUUID(), ignored -> new HashSet<>()).add(key);
        chunkViewers.computeIfAbsent(key, ignored -> new HashSet<>()).add(viewer.getUUID());
        for (UUID id : chunkAreas.getOrDefault(key, Set.of())) {
            Area area = areas.get(id);
            if (area != null && area.active && area.viewers.add(viewer.getUUID())) sendSnapshot(level, viewer, area);
        }
    }

    public void unwatch(ServerLevel level, ServerPlayer viewer, ChunkPos chunk) {
        long key = chunk.toLong();
        Set<Long> watched = watchedChunks.get(viewer.getUUID());
        if (watched != null && watched.remove(key) && watched.isEmpty()) watchedChunks.remove(viewer.getUUID());
        Set<UUID> viewers = chunkViewers.get(key);
        if (viewers != null && viewers.remove(viewer.getUUID()) && viewers.isEmpty()) chunkViewers.remove(key);
        for (UUID id : chunkAreas.getOrDefault(key, Set.of())) {
            Area area = areas.get(id);
            if (area != null && area.viewers.contains(viewer.getUUID())
                    && (watched == null || area.chunks.stream().noneMatch(watched::contains))) {
                area.viewers.remove(viewer.getUUID());
                PacketDistributor.sendToPlayer(viewer, new DomainNetwork.Remove(level.dimension().location(), area.id));
            }
        }
    }

    public void forgetViewer(UUID viewer) {
        Set<Long> watched = watchedChunks.remove(viewer);
        if (watched != null) for (long chunk : watched) {
            Set<UUID> ids = chunkViewers.get(chunk);
            if (ids != null && ids.remove(viewer) && ids.isEmpty()) chunkViewers.remove(chunk);
        }
        for (UUID id : activeAreas) {
            Area area = areas.get(id);
            if (area != null) area.viewers.remove(viewer);
        }
    }

    private void sendToExistingViewers(ServerLevel level, Area area) {
        Set<UUID> viewers = new HashSet<>();
        area.chunks.forEach(chunk -> viewers.addAll(chunkViewers.getOrDefault(chunk, Set.of())));
        for (UUID id : viewers) {
            ServerPlayer viewer = level.getServer().getPlayerList().getPlayer(id);
            if (viewer != null && viewer.serverLevel() == level && area.viewers.add(id)) sendSnapshot(level, viewer, area);
        }
    }

    /** Moving areas update existing viewers and withdraw from chunks that no longer overlap their volume. */
    private void refreshViewers(ServerLevel level, Area area) {
        Set<UUID> visible = new HashSet<>();
        area.chunks.forEach(chunk -> visible.addAll(chunkViewers.getOrDefault(chunk, Set.of())));
        for (UUID id : Set.copyOf(area.viewers)) if (!visible.contains(id)) {
            area.viewers.remove(id);
            ServerPlayer viewer = level.getServer().getPlayerList().getPlayer(id);
            if (viewer != null) PacketDistributor.sendToPlayer(viewer,
                    new DomainNetwork.Remove(level.dimension().location(), area.id));
        }
        for (UUID id : visible) {
            ServerPlayer viewer = level.getServer().getPlayerList().getPlayer(id);
            if (viewer != null && viewer.serverLevel() == level) {
                area.viewers.add(id);
                sendSnapshot(level, viewer, area);
            }
        }
    }

    private static void sendSnapshot(ServerLevel level, ServerPlayer viewer, Area area) {
        PacketDistributor.sendToPlayer(viewer, new DomainNetwork.Upsert(new DomainPresentation.Snapshot(area.id,
                level.dimension().location(), area.anchor, area.volume, area.age, area.remaining,
                level.getGameTime(), area.visual, area.state.withRemaining(area.remaining))));
    }

    private static void removeFromViewers(ServerLevel level, Area area) {
        for (UUID id : area.viewers) {
            ServerPlayer viewer = level.getServer().getPlayerList().getPlayer(id);
            if (viewer != null) PacketDistributor.sendToPlayer(viewer,
                    new DomainNetwork.Remove(level.dimension().location(), area.id));
        }
        area.viewers.clear();
    }

    /** Defer entity-join cleanup until normal level ticking, after the chunk and player connection are ready. */
    public void joining(LivingEntity entity) {
        if (entity.getPersistentData().contains(EFFECT_MARKER)) pendingCleanup.add(entity.getUUID());
        if (followingAreas.containsKey(entity.getUUID())) pendingFollowers.add(entity.getUUID());
    }

    /** Effects follow the area, not a target across unloading/logging out/changing dimensions. */
    public void leaving(LivingEntity entity) {
        UUID id = entity.getUUID();
        managed.keySet().removeIf(key -> key.target.equals(id));
        for (UUID active : activeAreas) {
            Area area = areas.get(active);
            if (area != null) area.effects.keySet().removeIf(key -> key.target.equals(id));
        }
        pendingCleanup.remove(id);
        cleanupResidual(entity);
        if (entity instanceof ServerPlayer) forgetViewer(id);
    }

    private static void cleanupResidual(LivingEntity entity) {
        CompoundTag markers = entity.getPersistentData().getCompound(EFFECT_MARKER);
        for (String key : markers.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id == null) continue;
            BuiltInRegistries.MOB_EFFECT.getHolder(id).ifPresent(effect -> {
                MobEffectInstance current = entity.getEffect(effect);
                if (owned(current, markers.getInt(key))) entity.removeEffect(effect);
            });
        }
        entity.getPersistentData().remove(EFFECT_MARKER);
    }

    private void reconcile(ServerLevel level) {
        Map<EffectKey, Integer> desired = new HashMap<>();
        for (UUID id : activeAreas) {
            Area area = areas.get(id);
            if (area != null) area.effects.forEach((key, amplifier) -> desired.merge(key, amplifier, Math::max));
        }

        for (EffectKey key : Set.copyOf(managed.keySet())) if (!desired.containsKey(key)) {
            Lease lease = managed.remove(key);
            if (level.getEntity(key.target) instanceof LivingEntity target) {
                MobEffectInstance current = target.getEffect(lease.effect);
                if (owned(current, lease.amplifier)) target.removeEffect(lease.effect);
                unmark(target, key.effect);
            }
        }
        for (var contribution : desired.entrySet()) {
            EffectKey key = contribution.getKey();
            if (!(level.getEntity(key.target) instanceof LivingEntity target) || !target.isAlive() || target.isRemoved()) {
                managed.remove(key);
                continue;
            }
            Holder<MobEffect> effect = BuiltInRegistries.MOB_EFFECT.getHolder(key.effect).orElse(null);
            if (effect == null) continue;
            int amplifier = contribution.getValue();
            Lease lease = managed.get(key);
            MobEffectInstance current = target.getEffect(effect);
            if (lease != null && lease.amplifier != amplifier && owned(current, lease.amplifier)) {
                target.removeEffect(effect);
                current = target.getEffect(effect);
            }
            // Longer/stronger effects from another source are not claimed by the area manager.
            boolean apply = current == null || current.getAmplifier() < amplifier
                    || current.getAmplifier() == amplifier && current.endsWithin(REFRESH_AT);
            if (apply && target.addEffect(new MobEffectInstance(effect, LEASE_TICKS, amplifier, false, false, true))) {
                managed.put(key, new Lease(effect, amplifier));
                mark(target, key.effect, amplifier);
            } else if (lease != null && !owned(target.getEffect(effect), lease.amplifier)) {
                managed.remove(key);
                unmark(target, key.effect);
            }
        }
    }

    private static boolean owned(@Nullable MobEffectInstance effect, int amplifier) {
        return effect != null && effect.getAmplifier() == amplifier && !effect.isInfiniteDuration()
                && effect.getDuration() <= LEASE_TICKS;
    }

    private static void mark(LivingEntity target, ResourceLocation effect, int amplifier) {
        CompoundTag markers = target.getPersistentData().getCompound(EFFECT_MARKER);
        markers.putInt(effect.toString(), amplifier);
        target.getPersistentData().put(EFFECT_MARKER, markers);
    }

    private static void unmark(LivingEntity target, ResourceLocation effect) {
        CompoundTag markers = target.getPersistentData().getCompound(EFFECT_MARKER);
        markers.remove(effect.toString());
        if (markers.isEmpty()) target.getPersistentData().remove(EFFECT_MARKER);
        else target.getPersistentData().put(EFFECT_MARKER, markers);
    }

    private record EffectKey(UUID target, ResourceLocation effect) {}
    private record Lease(Holder<MobEffect> effect, int amplifier) {}

    private static final class Area {
        final UUID id;
        final ResourceLocation behavior;
        Vec3 anchor;
        final SpellVolume volume;
        long centerChunk;
        long skipTick = Long.MIN_VALUE;
        int age;
        int remaining;
        final DamageOrigin origin;
        final CompoundTag data;
        final DomainVisual visual;
        final DomainState state;
        final Set<Long> chunks = new HashSet<>();
        final Set<UUID> viewers = new HashSet<>();
        final Map<EffectKey, Integer> effects = new HashMap<>();
        boolean active;
        boolean acceptingEffects;

        Area(UUID id, ResourceLocation behavior, Vec3 anchor, SpellVolume volume, int age, int remaining,
             DamageOrigin origin, CompoundTag data, DomainVisual visual, DomainState state) {
            this.id = id;
            this.behavior = behavior;
            this.anchor = anchor;
            this.volume = volume;
            this.centerChunk = ChunkPos.asLong(Mth.floor(anchor.x) >> 4, Mth.floor(anchor.z) >> 4);
            this.age = age;
            this.remaining = remaining;
            this.origin = origin;
            this.data = data;
            this.visual = visual;
            this.state = state;
        }

        boolean follow(ServerLevel level) {
            if (state.followingCaster() == null) return false;
            Entity entity = level.getEntity(state.followingCaster());
            if (entity instanceof LivingEntity living && living.isAlive()) {
                Vec3 next = living.position();
                boolean changed = anchor.distanceToSqr(next) > 1.0E-10;
                anchor = next;
                return changed;
            }
            return false;
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Id", id);
            tag.putString("Behavior", behavior.toString());
            tag.putDouble("X", anchor.x);
            tag.putDouble("Y", anchor.y);
            tag.putDouble("Z", anchor.z);
            tag.put("Volume", volume.save());
            tag.putInt("Age", age);
            tag.putInt("Remaining", remaining);
            tag.put("Origin", origin.save());
            tag.put("Data", data.copy());
            tag.put("Visual", visual.save());
            tag.put("State", state.withRemaining(remaining).save());
            return tag;
        }

        static Area load(CompoundTag tag, ResourceLocation behavior) {
            Vec3 anchor = new Vec3(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
            if (!Double.isFinite(anchor.x) || !Double.isFinite(anchor.y) || !Double.isFinite(anchor.z)
                    || tag.getInt("Age") < 0 || tag.getInt("Remaining") <= 0)
                throw new IllegalArgumentException("Invalid area lifetime or position");
            DomainState state = tag.contains("State", Tag.TAG_COMPOUND)
                    ? DomainState.load(tag.getCompound("State"))
                    : DomainState.fixed(0, SpellVolume.load(tag.getCompound("Volume")).radius(), tag.getInt("Remaining"));
            state = Objects.requireNonNull(DomainBehaviors.REGISTRY.get(behavior)
                    .normalizeLoadedState(anchor, state), "normalized domain state");
            return new Area(tag.getUUID("Id"), behavior, anchor, SpellVolume.load(tag.getCompound("Volume")),
                    tag.getInt("Age"), tag.getInt("Remaining"),
                    Objects.requireNonNull(DamageOrigin.load(tag.getCompound("Origin")), "origin"),
                    tag.getCompound("Data").copy(), DomainVisual.load(tag.getCompound("Visual")), state);
        }
    }

    private static final class Context implements DomainContext {
        private final ServerLevel level;
        private final Area area;
        @Nullable private List<LivingEntity> candidates;
        Context(ServerLevel level, Area area) { this.level = level; this.area = area; }
        @Override public UUID id() { return area.id; }
        @Override public ServerLevel level() { return level; }
        @Override public Vec3 anchor() { return area.anchor; }
        @Override public SpellVolume volume() { return area.volume; }
        @Override public int age() { return area.age; }
        @Override public int remaining() { return area.remaining; }
        @Override public DomainVisual visual() { return area.visual; }
        @Override public DomainState state() { return area.state.withRemaining(area.remaining); }
        @Override public DamageOrigin origin() { return area.origin; }
        @Override public CompoundTag data() { return area.data; }
        @Override @Nullable public LivingEntity caster() {
            Entity entity = level.getEntity(area.origin.caster());
            if (entity instanceof LivingEntity living) return living;
            return level.getServer().getPlayerList().getPlayer(area.origin.caster());
        }
        @Override public List<LivingEntity> targets(Predicate<LivingEntity> predicate) {
            Objects.requireNonNull(predicate, "predicate");
            if (candidates == null)
                candidates = level.getEntitiesOfClass(LivingEntity.class, area.volume.bounds(area.anchor).inflate(1.0E-6));
            return candidates.stream().filter(target -> target.isAlive() && !target.isRemoved()
                    && area.volume.intersects(area.anchor, target.getBoundingBox()) && predicate.test(target)).toList();
        }
        @Override public void maintainEffect(LivingEntity target, Holder<MobEffect> effect, int amplifier) {
            if (!area.acceptingEffects) throw new IllegalStateException("Maintain effects from onTick only");
            Objects.requireNonNull(target, "target");
            ResourceLocation effectId = BuiltInRegistries.MOB_EFFECT.getKey(Objects.requireNonNull(effect, "effect").value());
            if (effectId == null) throw new IllegalArgumentException("Area effect must be registered");
            if (amplifier < 0 || amplifier > 255) throw new IllegalArgumentException("Effect amplifier must be 0..255");
            if (target.level() == level && target.isAlive() && !target.isRemoved()
                    && area.volume.intersects(area.anchor, target.getBoundingBox()))
                area.effects.merge(new EffectKey(target.getUUID(), effectId), amplifier, Math::max);
        }
    }
}
