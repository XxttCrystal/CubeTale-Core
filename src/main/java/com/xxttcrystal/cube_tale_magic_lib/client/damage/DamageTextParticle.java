package com.xxttcrystal.cube_tale_magic_lib.client.damage;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.xxttcrystal.cube_tale_magic_lib.combat.display.DamageNumberPayload;
import com.xxttcrystal.cube_tale_magic_lib.combat.display.DamageNumberStyle;
import java.util.UUID;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Vanilla ParticleEngine owns motion/lifetime; its text is batched once at AFTER_PARTICLES. */
final class DamageTextParticle extends Particle {
    static final int LIFETIME_TICKS = 24;
    final int targetId;
    final UUID targetUuid;
    final DamageNumberStyle style;
    final boolean infinity;
    final String text;
    final float amount;
    final Vec3 origin;
    final long createdGameTime;
    private final double verticalAcceleration;
    boolean submitted;

    DamageTextParticle(ClientLevel level, DamageNumberPayload message, Vec3 position) {
        super(level, position.x, position.y, position.z);
        this.targetId = message.entityId();
        this.targetUuid = message.uuid();
        this.style = message.style();
        this.infinity = message.infinity();
        this.text = DamageNumberParticles.formatAmount(message.amount(), message.infinity());
        this.amount = message.amount();
        this.origin = position;
        this.createdGameTime = level.getGameTime();
        this.lifetime = LIFETIME_TICKS;
        this.hasPhysics = false;
        this.xd = (random.nextDouble() - 0.5) * 0.065;
        this.yd = 0.08 + random.nextDouble() * 0.025;
        this.zd = (random.nextDouble() - 0.5) * 0.065;
        // y(t) = v*t - g*t*t/2. With g*T/v = 1 + sqrt(2), y(T) = -v*v/(2*g):
        // the particle expires one maximum-rise height below its own randomized launch point.
        this.verticalAcceleration = this.yd * (1 + Math.sqrt(2)) / this.lifetime;
    }

    @Override public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        ++this.age;
        this.move(this.xd, this.yd - this.verticalAcceleration * 0.5, this.zd);
        this.xd *= 0.94;
        this.zd *= 0.94;
        this.yd -= this.verticalAcceleration;
        if (this.age >= this.lifetime) this.remove();
    }

    @Override public ParticleRenderType getRenderType() { return ParticleRenderType.NO_RENDER; }

    @Override public void render(VertexConsumer consumer, Camera camera, float partialTick) {
        // A single font batch in DamageNumberParticles.render avoids a separate GPU flush for every number.
    }

    Vec3 position(float partialTick) {
        return new Vec3(Mth.lerp(partialTick, xo, x), Mth.lerp(partialTick, yo, y), Mth.lerp(partialTick, zo, z));
    }

    AABB textBounds(float partialTick) {
        Vec3 position = position(partialTick);
        double radius = Math.max(0.4, text.length() * displayScale() * 3.5);
        return new AABB(position.x - radius, position.y - 0.15, position.z - radius,
                position.x + radius, position.y + 0.6, position.z + radius);
    }

    float opacity(float partialTick) {
        // Keep the ascent leg readable, then fade during the latter part of the fall.
        return Mth.clamp((lifetime - age - partialTick) / (lifetime * 0.4F), 0, 1);
    }

    float displayScale() { return infinity ? 0.043F : 0.027F; }

    DamageNumberParticles.Snapshot snapshot() {
        return new DamageNumberParticles.Snapshot(text, style, style.rgb(), infinity, targetUuid,
                new Vec3(x, y, z), age, lifetime, opacity(0), displayScale(), amount, origin, new Vec3(xd, yd, zd));
    }
}
