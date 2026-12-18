package com.xxttcrystal.cube_tale_magic_lib.api.damage;

import java.util.Objects;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** A vanilla damage source with an immutable, optional per-hit classification override. */
public class ClassifiedDamageSource extends DamageSource {
    @Nullable
    private final ResourceKey<DamageBranch> explicitBranch;

    public ClassifiedDamageSource(
            Holder<DamageType> type,
            @Nullable Entity direct,
            @Nullable Entity causing,
            @Nullable Vec3 rawPosition,
            @Nullable ResourceKey<DamageBranch> explicitBranch) {
        super(Objects.requireNonNull(type, "type"), direct, causing, rawPosition);
        if (explicitBranch != null) {
            DamageClassification.requireBranch(explicitBranch);
        }
        this.explicitBranch = explicitBranch;
    }

    /** Empty means that the damage type's current default classification is used. */
    public Optional<ResourceKey<DamageBranch>> explicitBranch() {
        return Optional.ofNullable(explicitBranch);
    }

    public ResourceKey<DamageBranch> branch() {
        return DamageClassification.branch(this);
    }

    /** Opt out of the attribute dodge roll for this hit only, independently of armor or invulnerability. */
    public boolean bypassesDodge() { return false; }

    public boolean isPhysicalDamage() {
        return DamageClassification.isPhysicalDamage(this);
    }

    public boolean isMagicDamage() {
        return DamageClassification.isMagicDamage(this);
    }

    public boolean isElementalDamage() {
        return DamageClassification.isElementalDamage(this);
    }

    /** Classification only; this does not enable true damage mechanics. */
    public boolean isTrueDamage() {
        return DamageClassification.isTrueDamage(this);
    }
}
