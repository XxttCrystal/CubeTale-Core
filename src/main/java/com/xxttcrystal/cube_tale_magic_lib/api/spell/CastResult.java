package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;

/** Outcome of a cast attempt. Failures carry a typed reason and a displayable message. */
public record CastResult(@Nullable CastFailure failure, Component message) {
    private static final CastResult SUCCESS = new CastResult(null, Component.empty());

    public static CastResult success() { return SUCCESS; }
    public static CastResult fail(CastFailure failure) { return new CastResult(failure, failure.message()); }
    public static CastResult fail(CastFailure failure, Component message) { return new CastResult(failure, message); }

    public boolean succeeded() { return failure == null; }
    public Optional<CastFailure> failureReason() { return Optional.ofNullable(failure); }
}
