package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import com.xxttcrystal.cube_tale_magic_lib.api.combat.OffensiveSnapshot;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.ProjectileCombat;
import com.xxttcrystal.cube_tale_magic_lib.combat.ProjectileCombatData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Projectile.class)
public abstract class ProjectileSnapshotMixin implements ProjectileCombatData {
    @Unique private OffensiveSnapshot cubeMagic$snapshot;
    @Unique private boolean cubeMagic$velocityApplied;
    @Unique private boolean cubeMagic$rotationLaunch;
    @Override public OffensiveSnapshot cubeMagic$getSnapshot() { return cubeMagic$snapshot; }
    @Override public void cubeMagic$setSnapshot(OffensiveSnapshot snapshot) { cubeMagic$snapshot = snapshot; }
    @Override public boolean cubeMagic$isVelocityApplied() { return cubeMagic$velocityApplied; }
    @Override public void cubeMagic$setVelocityApplied(boolean applied) { cubeMagic$velocityApplied = applied; }

    @Inject(method = "setOwner", at = @At("TAIL"))
    private void cubeMagic$ownerChanged(Entity owner, CallbackInfo ci) {
        ProjectileCombat.ownerChanged((Projectile)(Object)this);
    }

    @Inject(method = "shootFromRotation", at = @At("HEAD"))
    private void cubeMagic$beginRotationLaunch(Entity owner, float x, float y, float offset, float velocity, float inaccuracy, CallbackInfo ci) {
        cubeMagic$rotationLaunch = true;
    }

    @Inject(method = "shootFromRotation", at = @At("TAIL"))
    private void cubeMagic$endRotationLaunch(Entity owner, float x, float y, float offset, float velocity, float inaccuracy, CallbackInfo ci) {
        cubeMagic$rotationLaunch = false;
        ProjectileCombat.launch((Projectile)(Object)this);
    }

    @Inject(method = "shoot", at = @At("TAIL"))
    private void cubeMagic$launch(double x, double y, double z, float velocity, float inaccuracy, CallbackInfo ci) {
        if (!cubeMagic$rotationLaunch) ProjectileCombat.launch((Projectile)(Object)this);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void cubeMagic$constructorLaunch(CallbackInfo ci) {
        // Fireballs and custom shots can set their vector in constructors rather than shoot().
        if (!cubeMagic$velocityApplied) ProjectileCombat.launch((Projectile)(Object)this);
        ProjectileCombat.enforceVelocityLimit((Projectile)(Object)this);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void cubeMagic$saveSnapshot(CompoundTag tag, CallbackInfo ci) {
        if (cubeMagic$snapshot != null) tag.put("CubeMagicOffense", cubeMagic$snapshot.save());
        tag.putBoolean("CubeMagicVelocityApplied", cubeMagic$velocityApplied);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void cubeMagic$loadSnapshot(CompoundTag tag, CallbackInfo ci) {
        cubeMagic$snapshot = tag.contains("CubeMagicOffense")
                ? OffensiveSnapshot.load(tag.getCompound("CubeMagicOffense")) : null;
        cubeMagic$velocityApplied = tag.getBoolean("CubeMagicVelocityApplied");
    }
}
