package com.xxttcrystal.cube_tale_magic_lib.api.damage;

import com.xxttcrystal.cube_tale_magic_lib.api.combat.OffensiveSnapshot;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.OffensiveSnapshotSource;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** A hit carrying saved offensive attributes without requiring a persistent damage entity. */
public final class SnapshotDamageSource extends ClassifiedDamageSource implements OffensiveSnapshotSource {
    private final OffensiveSnapshot snapshot;

    public SnapshotDamageSource(
            Holder<DamageType> type,
            @Nullable Entity direct,
            @Nullable Entity causing,
            @Nullable Vec3 rawPosition,
            @Nullable ResourceKey<DamageBranch> explicitBranch,
            OffensiveSnapshot snapshot) {
        super(type, direct, causing, rawPosition, explicitBranch);
        this.snapshot = Objects.requireNonNull(snapshot, "snapshot");
    }

    @Override public OffensiveSnapshot offensiveSnapshot() { return snapshot; }
}
