package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.mojang.blaze3d.vertex.PoseStack;
import com.xxttcrystal.cube_tale_magic_lib.effect.ColdEffects;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import org.joml.Matrix4f;

/** Render-thread transforms keyed by the actual entity, never written back into shared model parts. */
public final class FrozenPose {
    private static final Map<LivingEntity, FrozenPose> POSES = new IdentityHashMap<>();
    private static final BlockParticleOption CHIPS =
            new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState());
    private static FrozenPose current;
    private final Map<ModelPart, Matrix4f> bones = new IdentityHashMap<>();
    private final List<Shard> shards = new ArrayList<>();
    private Matrix4f rotation, scale, toLocal;

    private record Shard(Matrix4f bone, float x, float y, float z, float size, float tilt) {}
    private FrozenPose() {}

    public static boolean frozen(LivingEntity entity) {
        return entity.isAlive() && !entity.isSpectator() && ColdEffects.visible(entity, ColdEffects.FROZEN.getId());
    }

    public static void render(LivingEntity entity, Runnable render) {
        FrozenPose previous = current;
        current = frozen(entity) ? POSES.computeIfAbsent(entity, ignored -> new FrozenPose()) : null;
        try { render.run(); }
        finally { current = previous; }
    }

    public static void transform(PoseStack pose, boolean rotating, Consumer<PoseStack> apply) {
        FrozenPose frame = current;
        if (frame == null) {
            apply.accept(pose);
            return;
        }
        Matrix4f saved = rotating ? frame.rotation : frame.scale;
        if (saved == null) {
            var local = new PoseStack();
            apply.accept(local);
            saved = local.last().pose();
            if (rotating) frame.rotation = saved;
            else frame.scale = saved;
        }
        pose.mulPose(saved);
    }

    public static boolean applyBone(ModelPart part, List<ModelPart.Cube> cubes, PoseStack pose) {
        FrozenPose frame = current;
        if (frame == null) return false;
        // Same order and units as ModelPart.translateAndRotate. The camera and world position stay live.
        Matrix4f bone = frame.bones.computeIfAbsent(part, p -> new Matrix4f()
                .translation(p.x / 16, p.y / 16, p.z / 16).rotateZYX(p.zRot, p.yRot, p.xRot)
                .scale(p.xScale, p.yScale, p.zScale));
        pose.mulPose(bone);
        if (frame.toLocal != null && !part.skipDraw && !cubes.isEmpty()) frame.attach(pose, cubes);
        return true;
    }

    // Sample only the base model's icy coat. This keeps equipment and duplicated skin layers
    // out of the anchor list and works for nested heads, quadrupeds and wings alike.
    private void attach(PoseStack pose, List<ModelPart.Cube> cubes) {
        for (var cube : cubes) {
            if (shards.size() >= 16) break;
            float w = cube.maxX - cube.minX, h = cube.maxY - cube.minY, d = cube.maxZ - cube.minZ;
            if (Math.max(w, Math.max(h, d)) < 3 || Math.min(w, Math.min(h, d)) < 1) continue;
            var bone = new Matrix4f(toLocal).mul(pose.last().pose());
            float size = Math.clamp((w + h + d) / 6f, 2f, 5f) / 16;
            int side = (shards.size() & 1) == 0 ? 1 : -1;
            float x = side > 0 ? cube.maxX : cube.minX;
            shards.add(new Shard(bone, x / 16, (cube.minY + .32f*h) / 16,
                    (cube.minZ + .38f*d) / 16, size, 18 * side));
            if (shards.size() < 16 && (w + h + d) >= 15) {
                shards.add(new Shard(bone, (cube.minX + (side > 0 ? .18f : .82f)*w) / 16,
                        (cube.minY + .72f*h) / 16, cube.maxZ / 16, size * .78f, -27 * side));
            }
        }
    }

    static void coat(PoseStack pose, MultiBufferSource buffers, int light, Runnable draw) {
        var frame = current;
        if (frame == null) {
            draw.run();
            return;
        }
        if (frame.shards.isEmpty()) frame.toLocal = new Matrix4f(pose.last().pose()).invert();
        try { draw.run(); }
        finally { frame.toLocal = null; }
        for (var ice : frame.shards) {
            pose.pushPose();
            pose.mulPose(ice.bone);
            ColdLayer.shard(pose, buffers, light, ice.x, ice.y, ice.z, ice.size, ice.tilt);
            pose.popPose();
        }
    }

    static void clear() { POSES.clear(); }

    static void tick(Minecraft mc) {
        if (mc.level == null) {
            clear();
            return;
        }
        if (mc.isPaused()) return;
        // Include the local player in first person and entities that have yet to enter the frustum.
        for (var entity : mc.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity actor && frozen(actor))
                POSES.computeIfAbsent(actor, ignored -> new FrozenPose());
        }
        int sounds = 0, particles = 0;
        var camera = mc.gameRenderer.getMainCamera().getPosition();
        for (var it = POSES.keySet().iterator(); it.hasNext();) {
            var actor = it.next();
            if (actor.level() != mc.level || actor.isRemoved() || !actor.isAlive() || actor.isSpectator()) {
                it.remove();
                continue;
            }
            if (frozen(actor)) continue;
            it.remove();
            double distance = actor.distanceToSqr(camera);
            if (actor.isInvisible() || distance > 32 * 32) continue;
            var rng = mc.level.random;
            if (distance < 16 * 16 && sounds++ < 5)
                mc.level.playLocalSound(actor.getX(), actor.getY(.55), actor.getZ(),
                        Blocks.ICE.defaultBlockState().getSoundType().getBreakSound(), SoundSource.BLOCKS,
                        .85f, .85f + rng.nextFloat() * .22f, false);
            int count = Math.clamp((int)(actor.getBbHeight() * 14), 12, 42);
            for (int i = 0; i < count && particles < 320; i++, particles++) {
                double angle = rng.nextDouble() * Math.PI * 2;
                double x = Math.cos(angle), z = Math.sin(angle), r = actor.getBbWidth() * .55;
                var chip = mc.particleEngine.createParticle(i % 5 == 0 ? ParticleTypes.ITEM_SNOWBALL : CHIPS,
                        actor.getX() + x*r, actor.getY(rng.nextDouble()), actor.getZ() + z*r, 0, 0, 0);
                if (chip == null) continue;
                double speed = .06 + rng.nextDouble() * .14;
                chip.setParticleSpeed(x * speed, .02 + rng.nextDouble() * .17, z * speed);
                chip.setLifetime(7 + rng.nextInt(11));
            }
        }
    }
}
