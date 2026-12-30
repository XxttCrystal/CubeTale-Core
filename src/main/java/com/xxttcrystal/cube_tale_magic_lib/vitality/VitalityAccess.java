package com.xxttcrystal.cube_tale_magic_lib.vitality;

import net.minecraft.world.damagesource.DamageSource;

/** Internal narrow access to vanilla storage, without recursively invoking the public setters. */
public interface VitalityAccess {
    void ctml$setRawHealth(float health);
    void ctml$setRawAbsorption(float absorption);
    boolean ctml$tryTotem(DamageSource source);
    void ctml$recordHealthLoss(DamageSource source);
    boolean ctml$isActuallyDead();
    default boolean ctml$hasSpawnProtection() { return false; }
}
