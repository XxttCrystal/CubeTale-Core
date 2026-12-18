package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.projectile.SpellProjectile;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.projectile.SpellTrail;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * GLSL spell effects: trails behind {@link SpellProjectile}s and glow orbs for projectile renderers, all drawn by the
 * {@code spell_trail} program. Trail points are recorded every client tick and keep fading after their projectile is
 * removed, so smoke lingers where the shot passed.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class SpellEffectRenderer {
    private static final int MAX_TRAILS = 512;
    @Nullable
    private static ShaderInstance shader;
    /** Additive light: glow ribbons and orbs. */
    public static final RenderType GLOW = type("glow", RenderStateShard.LIGHTNING_TRANSPARENCY);
    /** Alpha-blended smoke. */
    public static final RenderType SMOKE = type("smoke", RenderStateShard.TRANSLUCENT_TRANSPARENCY);

    private record Point(Vec3 pos, long tick) {}

    private static final class Trail {
        final List<SpellTrail> styles;
        final ArrayDeque<Point> points = new ArrayDeque<>();
        final int lifetime;
        boolean alive = true;

        Trail(List<SpellTrail> styles) {
            this.styles = styles;
            this.lifetime = styles.stream().mapToInt(SpellTrail::lifetime).max().orElse(1);
        }
    }

    private static final Map<Integer, Trail> TRAILS = new HashMap<>();

    private SpellEffectRenderer() {}

    private static RenderType type(String name, RenderStateShard.TransparencyStateShard transparency) {
        return RenderType.create(CubeTaleMagicLib.MOD_ID + "_spell_" + name, DefaultVertexFormat.POSITION_TEX_COLOR,
                VertexFormat.Mode.QUADS, 8192, false, true, RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(() -> shader))
                        .setTransparencyState(transparency)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false));
    }

    @EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class ModEvents {
        @SubscribeEvent
        static void registerShader(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "spell_trail"),
                    DefaultVertexFormat.POSITION_TEX_COLOR), loaded -> shader = loaded);
        }
    }

    /** Number of trails being tracked or fading, for tests. */
    public static int trailCount() { return TRAILS.size(); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            TRAILS.clear();
            return;
        }
        long now = level.getGameTime();
        TRAILS.values().forEach(trail -> trail.alive = false);
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof SpellProjectile projectile) || projectile.isRemoved() || projectile.trails().isEmpty()) continue;
            Trail trail = TRAILS.get(entity.getId());
            if (trail == null) {
                if (TRAILS.size() >= MAX_TRAILS) continue;
                trail = new Trail(projectile.trails());
                TRAILS.put(entity.getId(), trail);
            }
            trail.alive = true;
            trail.points.addFirst(new Point(entity.position(), now));
        }
        Iterator<Trail> it = TRAILS.values().iterator();
        while (it.hasNext()) {
            Trail trail = it.next();
            while (!trail.points.isEmpty() && now - trail.points.peekLast().tick() > trail.lifetime + 1)
                trail.points.removeLast(); // one expired point stays to interpolate the zero-width tail
            if (!trail.alive && trail.points.isEmpty()) it.remove();
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (shader == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            // Entity renderers draw orbs later in the frame with the same program; the clock is set once per frame.
            shader.safeGetUniform("TrailTime").set((minecraft.level.getGameTime() % 24000 + partial) / 20f);
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || TRAILS.isEmpty()) return;
        double now = minecraft.level.getGameTime() + partial;
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        Matrix4f matrix = pose.last().pose();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        for (SpellTrail.Style style : SpellTrail.Style.values()) {
            VertexConsumer consumer = buffers.getBuffer(style == SpellTrail.Style.GLOW ? GLOW : SMOKE);
            TRAILS.forEach((id, trail) -> {
                Entity entity = trail.alive ? minecraft.level.getEntity(id) : null;
                Vec3 head = entity != null ? entity.getPosition(partial).add(0, entity.getBbHeight() / 2, 0) : null;
                double lift = entity != null ? entity.getBbHeight() / 2 : 0.15;
                for (SpellTrail spec : trail.styles)
                    if (spec.style() == style) ribbon(consumer, matrix, camera, trail, spec, head, lift, now);
            });
            buffers.endBatch(style == SpellTrail.Style.GLOW ? GLOW : SMOKE);
        }
        pose.popPose();
    }

    /** Sub-steps per sampled segment, so the S-shaped width stays smooth even on fast, sparsely sampled shots. */
    private static final int TAPER_STEPS = 4;

    private static void ribbon(VertexConsumer consumer, Matrix4f matrix, Vec3 camera, Trail trail, SpellTrail spec,
                               @Nullable Vec3 head, double lift, double now) {
        if (trail.points.isEmpty()) return;
        // A young shot has no samples old enough to reach age 1; taper over the part that exists so its spawn end is
        // still a point. Colour and fade keep the real age.
        double span = Math.clamp((now - trail.points.peekLast().tick()) / spec.lifetime(), 1e-3, 1);
        Vec3 previous = head;
        double previousAge = 0;
        for (Point point : trail.points) {
            double age = (now - point.tick()) / spec.lifetime();
            Vec3 pos = point.pos().add(0, lift, 0);
            if (previous != null && previous.distanceToSqr(pos) > 1e-6) {
                double from = Math.max(0, previousAge);
                if (age >= 1) {
                    // End exactly at age 1, where the width reaches zero, instead of cutting at the last live sample.
                    double t = age > from ? (1 - from) / (age - from) : 1;
                    taperedSegment(consumer, matrix, camera, previous, from, previous.lerp(pos, t), 1, spec, span);
                    return;
                }
                taperedSegment(consumer, matrix, camera, previous, from, pos, age, spec, span);
            }
            if (age >= 1) return;
            previous = pos;
            previousAge = age;
        }
    }

    private static void taperedSegment(VertexConsumer consumer, Matrix4f matrix, Vec3 camera, Vec3 a, double ageA,
                                       Vec3 b, double ageB, SpellTrail spec, double span) {
        for (int i = 0; i < TAPER_STEPS; i++) {
            double t0 = (double) i / TAPER_STEPS, t1 = (double) (i + 1) / TAPER_STEPS;
            segment(consumer, matrix, camera, a.lerp(b, t0), ageA + (ageB - ageA) * t0, a.lerp(b, t1),
                    ageA + (ageB - ageA) * t1, spec, span);
        }
    }

    private static void segment(VertexConsumer consumer, Matrix4f matrix, Vec3 camera, Vec3 a, double ageA, Vec3 b,
                                double ageB, SpellTrail spec, double span) {
        Vec3 axis = b.subtract(a);
        Vec3 side = axis.cross(camera.subtract(a.add(b).scale(0.5)));
        if (side.lengthSqr() < 1e-10) return;
        side = side.normalize();
        boolean smoke = spec.style() == SpellTrail.Style.SMOKE;
        float offset = smoke ? 2 : 0;
        Vec3 sa = side.scale(width(spec, ageA, span) / 2), sb = side.scale(width(spec, ageB, span) / 2);
        int ca = colour(spec, ageA), cb = colour(spec, ageB);
        vertex(consumer, matrix, a.subtract(sa), ca, -1, offset + (float) ageA);
        vertex(consumer, matrix, a.add(sa), ca, 1, offset + (float) ageA);
        vertex(consumer, matrix, b.add(sb), cb, 1, offset + (float) ageB);
        vertex(consumer, matrix, b.subtract(sb), cb, -1, offset + (float) ageB);
    }

    private static double width(SpellTrail spec, double age, double span) {
        double spread = spec.style() == SpellTrail.Style.SMOKE ? 1 + age * 1.8 : 1;
        return spec.width() * spread * taper(age / span);
    }

    /**
     * Width profile along the whole trail: 1 at the projectile, an S-shaped (smootherstep) fall over the full
     * length, exactly 0 at the tail, so a trail narrows to a point instead of ending in a cut.
     */
    public static double taper(double age) {
        double t = Math.clamp(age, 0, 1);
        return 1 - t * t * t * (t * (t * 6 - 15) + 10);
    }

    private static int colour(SpellTrail spec, double age) {
        float t = (float) Math.min(1, Math.max(0, age));
        int a = spec.headArgb(), b = spec.tailArgb();
        int alpha = (int) (((a >>> 24) & 0xFF) * (1 - t) + ((b >>> 24) & 0xFF) * t);
        int red = (int) (((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int green = (int) (((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int blue = (int) ((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return alpha << 24 | red << 16 | green << 8 | blue;
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, Vec3 pos, int argb, float u, float v) {
        consumer.addVertex(matrix, (float) pos.x, (float) pos.y, (float) pos.z).setColor(argb).setUv(u, v);
    }

    /**
     * A glowing polyline in world space (pose already translated by {@code -camera}), each segment a camera-facing glow
     * ribbon of {@code width} blocks: white core and coloured halo. For electric arcs pass jittered points. {@code fade}
     * 0..1 dims the whole line (0 full brightness, 1 invisible). Use the {@link #GLOW} buffer.
     */
    public static void polyline(VertexConsumer consumer, Matrix4f matrix, Vec3 camera, List<Vec3> points, float width,
                                int argb, float fade) {
        float age = Math.max(0, Math.min(1, fade));
        for (int i = 1; i < points.size(); i++) {
            Vec3 a = points.get(i - 1), b = points.get(i);
            Vec3 side = b.subtract(a).cross(camera.subtract(a.add(b).scale(0.5)));
            if (side.lengthSqr() < 1e-10) continue;
            side = side.normalize().scale(width / 2);
            vertex(consumer, matrix, a.subtract(side), argb, -1, age);
            vertex(consumer, matrix, a.add(side), argb, 1, age);
            vertex(consumer, matrix, b.add(side), argb, 1, age);
            vertex(consumer, matrix, b.subtract(side), argb, -1, age);
        }
    }

    /**
     * A glowing cube of half-size {@code half} blocks centred on the pose origin: translucent faces with a bright rim,
     * for Dungeons-style layered projectiles (rotate the pose for a spin).
     */
    public static void cube(PoseStack pose, MultiBufferSource buffers, float half, int argb) {
        VertexConsumer consumer = buffers.getBuffer(GLOW);
        Matrix4f m = pose.last().pose();
        float h = half;
        float[][] faces = {
                {-h, -h, h, h, -h, h, h, h, h, -h, h, h}, {h, -h, -h, -h, -h, -h, -h, h, -h, h, h, -h},
                {h, -h, h, h, -h, -h, h, h, -h, h, h, h}, {-h, -h, -h, -h, -h, h, -h, h, h, -h, h, -h},
                {-h, h, h, h, h, h, h, h, -h, -h, h, -h}, {-h, -h, -h, h, -h, -h, h, -h, h, -h, -h, h}};
        float[][] uv = {{-1, 7}, {1, 7}, {1, 9}, {-1, 9}};
        for (float[] f : faces)
            for (int i = 0; i < 4; i++)
                consumer.addVertex(m, f[i * 3], f[i * 3 + 1], f[i * 3 + 2]).setColor(argb).setUv(uv[i][0], uv[i][1]);
    }

    /**
     * A camera-facing glow orb at the pose origin, for entity renderers. The pose must already face the camera
     * (multiply by {@code entityRenderDispatcher.cameraOrientation()}); {@code radius} is in blocks.
     */
    public static void orb(PoseStack pose, MultiBufferSource buffers, float radius, int argb) {
        VertexConsumer consumer = buffers.getBuffer(GLOW);
        Matrix4f matrix = pose.last().pose();
        consumer.addVertex(matrix, -radius, -radius, 0).setColor(argb).setUv(-1, 4);
        consumer.addVertex(matrix, radius, -radius, 0).setColor(argb).setUv(1, 4);
        consumer.addVertex(matrix, radius, radius, 0).setColor(argb).setUv(1, 6);
        consumer.addVertex(matrix, -radius, radius, 0).setColor(argb).setUv(-1, 6);
    }
}
