package com.xxttcrystal.cube_tale_magic_lib.api.spell.domain;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRelations.DamageOrigin;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellVolume;
import com.xxttcrystal.cube_tale_magic_lib.registry.DomainBehaviors;
import com.xxttcrystal.cube_tale_magic_lib.spell.domain.DomainEvents;
import com.xxttcrystal.cube_tale_magic_lib.spell.domain.DomainNetwork;
import com.xxttcrystal.cube_tale_magic_lib.spell.domain.DomainSavedData;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;

/** Persistent entity-free areas. All gameplay entry points require the logical server thread. */
public final class SpellDomains {
    private SpellDomains() {}

    public static void register(IEventBus bus) {
        DomainBehaviors.register(bus);
        DomainNetwork.register(bus);
        DomainEvents.register();
    }

    /** Spawns at a fixed bottom-centre anchor and defensively copies caller-owned data. */
    public static UUID spawn(ServerLevel level, Holder<SpellDomainBehavior> behavior, Vec3 anchor,
                             SpellVolume volume, int ticks, DamageOrigin origin, CompoundTag data,
                             DomainVisual visual) {
        return DomainSavedData.get(level).spawn(level, behavior, anchor, volume, ticks, origin, data, visual);
    }

    public static UUID spawn(ServerLevel level, Holder<SpellDomainBehavior> behavior, Vec3 anchor,
                             SpellVolume volume, int ticks, DamageOrigin origin, CompoundTag data,
                             DomainVisual visual, DomainState state) {
        return DomainSavedData.get(level).spawn(level, behavior, anchor, volume, ticks, origin, data, visual, state);
    }

    /** Returns whether an area existed. Removing it immediately reconciles effects from remaining areas. */
    public static boolean cancel(ServerLevel level, UUID id) { return DomainSavedData.get(level).cancel(level, id); }

    /** Immutable diagnostic views, including unloaded/paused areas. */
    public static List<View> views(ServerLevel level) { return DomainSavedData.get(level).views(); }

    /** Tests active instances of one behavior in this dimension. Do not retain the callback context. */
    public static boolean anyActive(ServerLevel level, Holder<SpellDomainBehavior> behavior,
                                    Predicate<DomainContext> predicate) {
        return DomainSavedData.get(level).anyActive(level, behavior, predicate);
    }

    public record View(UUID id, Vec3 anchor, SpellVolume volume, int age, int remaining,
                       DomainVisual visual, boolean paused) {}
}
