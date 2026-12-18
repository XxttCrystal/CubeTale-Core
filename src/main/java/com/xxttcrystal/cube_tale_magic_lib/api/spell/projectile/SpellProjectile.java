package com.xxttcrystal.cube_tale_magic_lib.api.spell.projectile;

import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageBranch;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageHelper;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellDamage;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRelations;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Straight-flying spell projectile: no gravity, no drag, removed after {@link #maxDistance()} blocks of travel or on
 * the first hit. Entity hits deal the payload set at launch through {@link SpellDamage} (spell invulnerability rule)
 * and may ignite; block hits only end the flight, they never set fire or break blocks. The launch velocity goes
 * through the library's projectile pipeline once ({@code projectile_velocity_multiplier}).
 *
 * <p>Presentation is declared, not hand-written: {@link #trails()} lists GLSL ribbons drawn behind the projectile by
 * the client trail renderer, which keeps fading points after the projectile is gone.
 */
public abstract class SpellProjectile extends Projectile {
    @Nullable
    private SpellRelations.DamageOrigin damageOrigin;
    private float damage;
    @Nullable
    private ResourceKey<DamageType> damageType;
    @Nullable
    private ResourceKey<DamageBranch> branch;
    private float igniteSeconds;
    private double travelled;
    private double maxDistance = 32;

    protected SpellProjectile(EntityType<? extends SpellProjectile> type, Level level) {
        super(type, level);
        noPhysics = false;
    }

    /** Places the projectile at {@code from}, aims it at {@code towards} and launches it at {@code speed} blocks/tick. */
    public SpellProjectile launch(LivingEntity owner, Vec3 from, Vec3 towards, double speed) {
        setOwner(owner);
        moveTo(from.x, from.y, from.z, owner.getYRot(), owner.getXRot());
        Vec3 direction = towards.subtract(from);
        if (direction.lengthSqr() < 1e-6) direction = owner.getViewVector(1);
        shoot(direction.x, direction.y, direction.z, (float) speed, 0);
        return this;
    }

    @Override
    public void setOwner(@Nullable Entity owner) {
        super.setOwner(owner);
        if (owner != null) damageOrigin = SpellRelations.DamageOrigin.capture(owner);
    }

    /** Friendly entities still block the shot; this check only gates its damage and side effects. */
    public boolean canDamage(Entity target) {
        Entity owner = getOwner();
        if (owner != null) damageOrigin = SpellRelations.DamageOrigin.capture(owner);
        return damageOrigin == null ? SpellRelations.canDamage(owner, target)
                : SpellRelations.canDamage(damageOrigin, owner, target);
    }

    /** Damage dealt on an entity hit; {@code branch} null uses the type's default branch. */
    public SpellProjectile payload(float amount, ResourceKey<DamageType> type, @Nullable ResourceKey<DamageBranch> branch) {
        this.damage = amount;
        this.damageType = type;
        this.branch = branch;
        return this;
    }

    /** Sets entities hit on fire for this many seconds (0 = none). */
    public SpellProjectile ignite(float seconds) {
        this.igniteSeconds = Math.max(0, seconds);
        return this;
    }

    public SpellProjectile maxDistance(double blocks) {
        this.maxDistance = Math.max(0, blocks);
        return this;
    }

    public double maxDistance() { return maxDistance; }
    public float damage() { return damage; }
    public float igniteSeconds() { return igniteSeconds; }

    /** Trails drawn behind this projectile on the client; constant per type. */
    public List<SpellTrail> trails() { return List.of(); }

    /** Client-side effects every tick (particles); positions are the current and previous positions. */
    protected void clientTick(Vec3 from, Vec3 to) {}

    /** Server-side impact effects (particles, sounds) at the hit point, before removal. */
    protected void impact(ServerLevel level, Vec3 point, HitResult hit) {}

    // ---------------------------------------------------------------- flight

    @Override
    public void tick() {
        super.tick();
        Vec3 from = position();
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS && !net.neoforged.neoforge.event.EventHooks.onProjectileImpact(this, hit)) {
            hitTargetOrDeflectSelf(hit);
            if (isRemoved()) return;
        }
        checkInsideBlocks();
        Vec3 motion = getDeltaMovement();
        Vec3 to = from.add(motion);
        ProjectileUtil.rotateTowardsMovement(this, 1);
        setPos(to);
        travelled += motion.length();
        if (level().isClientSide) clientTick(from, to);
        else if (travelled >= maxDistance) {
            impact((ServerLevel) level(), to, BlockHitResult.miss(to, net.minecraft.core.Direction.UP, blockPosition()));
            discard();
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (!(level() instanceof ServerLevel) || damageType == null) return;
        Entity target = result.getEntity();
        Entity owner = getOwner();
        if (!canDamage(target)) return;
        int previousFire = target.getRemainingFireTicks();
        boolean hurt = false;
        try {
            // Ignite before hurt so a lethal fireball retains the usual cooked-drop behaviour.
            if (igniteSeconds > 0) target.igniteForSeconds(igniteSeconds);
            var source = DamageHelper.source(level(), damageType, branch, this, owner, null);
            hurt = SpellDamage.hurt(target, source, damage);
        } finally {
            if (!hurt && igniteSeconds > 0) target.setRemainingFireTicks(previousFire);
        }
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (level() instanceof ServerLevel server) {
            impact(server, result.getLocation(), result);
            discard();
        }
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        return super.canHitEntity(entity) && !entity.noPhysics && !(entity instanceof SpellProjectile);
    }

    @Override
    public boolean isNoGravity() { return true; }

    @Override
    public boolean isOnFire() { return false; }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        double size = getBoundingBox().getSize() * 4 * 64;
        return distance < size * size || distance < 64 * 64;
    }

    @Override
    public float getLightLevelDependentMagicValue() { return 1; }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (damageOrigin != null) tag.put("SpellDamageOrigin", damageOrigin.save());
        tag.putFloat("SpellDamage", damage);
        if (damageType != null) tag.putString("SpellDamageType", damageType.location().toString());
        if (branch != null) tag.putString("SpellDamageBranch", branch.location().toString());
        tag.putFloat("SpellIgnite", igniteSeconds);
        tag.putDouble("SpellTravelled", travelled);
        tag.putDouble("SpellMaxDistance", maxDistance);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        damageOrigin = SpellRelations.DamageOrigin.load(tag.getCompound("SpellDamageOrigin"));
        damage = tag.getFloat("SpellDamage");
        damageType = key(tag, "SpellDamageType", Registries.DAMAGE_TYPE);
        branch = key(tag, "SpellDamageBranch", com.xxttcrystal.cube_tale_magic_lib.registry.DamageBranches.REGISTRY_KEY);
        igniteSeconds = tag.getFloat("SpellIgnite");
        travelled = tag.getDouble("SpellTravelled");
        if (tag.contains("SpellMaxDistance")) maxDistance = tag.getDouble("SpellMaxDistance");
    }

    @Nullable
    private static <T> ResourceKey<T> key(CompoundTag tag, String name, ResourceKey<? extends net.minecraft.core.Registry<T>> registry) {
        if (!tag.contains(name)) return null;
        ResourceLocation id = ResourceLocation.tryParse(tag.getString(name));
        return id == null ? null : ResourceKey.create(registry, id);
    }
}
