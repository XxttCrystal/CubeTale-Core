package com.xxttcrystal.cube_tale_magic_lib.utility;

import net.minecraft.resources.ResourceLocation;

/** Internal, transient item-use prediction state; deliberately not a spell-charge API. */
public interface ChargeState {
    void cubeMagic$correctCharge(long session, int hand, ResourceLocation item, int remaining, double fraction);
    void cubeMagic$replyCharge(long predictionSession);
}
