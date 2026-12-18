package com.xxttcrystal.cube_tale_magic_lib.api.spell.domain;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;

/** Authoritative gameplay state shared by a domain runtime and its client presentation. */
public record DomainState(int form, double radius, int remaining,
                          @Nullable UUID followingCaster, @Nullable SpellTarget lockedTarget) {
    public DomainState {
        if (form < 0) throw new IllegalArgumentException("Domain form must be non-negative");
        if (!Double.isFinite(radius) || radius <= 0) throw new IllegalArgumentException("Domain radius must be positive");
        if (remaining < 0) throw new IllegalArgumentException("Domain remaining time must be non-negative");
        lockedTarget = lockedTarget == null ? SpellTarget.NONE : lockedTarget;
    }

    public static DomainState fixed(int form, double radius, int remaining) {
        return new DomainState(form, radius, remaining, null, SpellTarget.NONE);
    }

    public DomainState withRemaining(int value) {
        return new DomainState(form, radius, value, followingCaster, lockedTarget);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Form", form);
        tag.putDouble("Radius", radius);
        tag.putInt("Remaining", remaining);
        if (followingCaster != null) tag.putUUID("FollowingCaster", followingCaster);
        tag.put("LockedTarget", SpellTarget.save(lockedTarget));
        return tag;
    }

    public static DomainState load(CompoundTag tag) {
        UUID follower = tag.hasUUID("FollowingCaster") ? tag.getUUID("FollowingCaster") : null;
        SpellTarget target = tag.contains("LockedTarget") ? SpellTarget.load(tag.getCompound("LockedTarget")) : SpellTarget.NONE;
        return new DomainState(Math.max(0, tag.getInt("Form")), tag.getDouble("Radius"),
                tag.getInt("Remaining"), follower, target);
    }
}
