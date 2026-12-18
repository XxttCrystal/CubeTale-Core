package com.xxttcrystal.cube_tale_magic_lib.api.spell.domain;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellVolume;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Client-neutral packet callback boundary. Client renderers install receivers during client setup. */
public final class DomainPresentation {
    private static Consumer<Snapshot> upsert = snapshot -> {};
    private static BiConsumer<ResourceLocation, UUID> remove = (dimension, id) -> {};

    private DomainPresentation() {}

    /** A running snapshot. Pause/unwatch/end arrive as remove; resume arrives as a fresh snapshot. */
    public record Snapshot(UUID id, ResourceLocation dimension, Vec3 anchor, SpellVolume volume,
                           int age, int remaining, long serverTime, DomainVisual visual, DomainState state) {
        public Snapshot(UUID id, ResourceLocation dimension, Vec3 anchor, SpellVolume volume,
                        int age, int remaining, long serverTime, DomainVisual visual) {
            this(id, dimension, anchor, volume, age, remaining, serverTime, visual,
                    DomainState.fixed(0, volume.radius(), remaining));
        }
    }

    public static void setReceivers(Consumer<Snapshot> onUpsert, BiConsumer<ResourceLocation, UUID> onRemove) {
        upsert = Objects.requireNonNull(onUpsert, "onUpsert");
        remove = Objects.requireNonNull(onRemove, "onRemove");
    }

    /** Called by the packet handler on the client game thread. */
    public static void accept(Snapshot snapshot) { upsert.accept(snapshot); }
    public static void remove(ResourceLocation dimension, UUID id) { remove.accept(dimension, id); }
}
