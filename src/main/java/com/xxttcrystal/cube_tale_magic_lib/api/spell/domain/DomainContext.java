package com.xxttcrystal.cube_tale_magic_lib.api.spell.domain;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRelations.DamageOrigin;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellVolume;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** An area callback's current view. References to this view or queried entities must not be retained. */
public interface DomainContext {
    UUID id();
    ServerLevel level();
    Vec3 anchor();
    SpellVolume volume();
    int age();
    int remaining();
    DomainState state();
    DomainVisual visual();
    DamageOrigin origin();
    @Nullable LivingEntity caster();

    /** Mutable per-area persistent data, copied when spawning. Changes are saved with the area. */
    CompoundTag data();

    /** Local query using entity bounding-box intersection with the actual volume. No chunks are loaded. */
    List<LivingEntity> targets(Predicate<LivingEntity> predicate);

    default List<LivingEntity> entities() { return targets(entity -> true); }

    /**
     * Contributes an effect for this tick only. The runtime combines overlapping contributions by
     * highest amplifier, removes effects on exit and lowers the amplifier immediately on downgrade.
     * Call from onTick; use a dedicated area effect when non-area uses need independent ownership.
     */
    void maintainEffect(LivingEntity target, Holder<MobEffect> effect, int amplifier);
}
