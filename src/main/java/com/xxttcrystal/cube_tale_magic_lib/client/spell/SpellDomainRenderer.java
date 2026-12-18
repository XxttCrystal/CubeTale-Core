package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellVolume;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.DomainPresentation;
import com.xxttcrystal.cube_tale_magic_lib.client.effect.RuneScriptRenderer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Client-only domain snapshots. Animation is inferred from area age, without entities, particles or tick packets.
 * The server supplies only geometry and registry-free presentation hints; the library has no content dependency.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class SpellDomainRenderer {
    private static final int MAX_DOMAINS = 512;
    private static final double RANGE_SQUARED = 96 * 96;
    private static final int INITIAL_WIND_RIBBONS = 10, MAX_WIND_RIBBONS = 24;
    private static final double PIXEL = 1.0 / 16;
    // The 32 x 16 texture keeps its native pixel scale; its stroke is one texel wide.
    private static final double WIND_LENGTH = 32 * PIXEL;
    private static final double WIND_SURFACE_HEIGHT = 16 * PIXEL;
    private static final int INITIAL_BOUNDARY_STRIPS = 8, MAX_BOUNDARY_STRIPS = 20;
    private static final double MAX_WIND_HEIGHT = 3;
    private static final RenderType BOUNDARY_STRIP_TYPE = RenderType.create("cube_tale_magic_lib_domain_boundary_wind",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 4096, false, true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));
    private static final Map<UUID, Live> DOMAINS = new HashMap<>();
    private static final Map<ResourceLocation, RenderType> WIND_TYPES = new HashMap<>();
    private static ResourceLocation dimension;
    private static int renderedDomains;

    record Live(DomainPresentation.Snapshot snapshot, long received) {
        float elapsed(long now, float partial) { return Math.max(0, now - received + partial); }
        float age(long now, float partial) { return snapshot.age() + elapsed(now, partial); }
        // The server owns removal. Keep a faint final frame if local prediction gets ahead during lag.
        float remaining(long now, float partial) { return Math.max(1, snapshot.remaining() - elapsed(now, partial)); }
        double duration() { return Math.max(1, (double) snapshot.age() + snapshot.remaining()); }
        double progress(long now, float partial) { return Math.clamp(age(now, partial) / duration(), 0, 1); }
        double runeTravel(long now, float partial) {
            double age = age(now, partial), duration = duration();
            double within = Math.min(age, duration);
            // Integral of speed 2 + 2 * progress. After predicted expiry continue at the final speed.
            return 2 * within + within * within / duration + 4 * Math.max(0, age - duration);
        }
    }

    private SpellDomainRenderer() {}

    @EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Registration {
        @SubscribeEvent
        static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> DomainPresentation.setReceivers(SpellDomainRenderer::upsert, SpellDomainRenderer::remove));
        }
    }

    private static void upsert(DomainPresentation.Snapshot snapshot) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(snapshot.dimension())) return;
        updateDimension(snapshot.dimension());
        if (!DOMAINS.containsKey(snapshot.id()) && DOMAINS.size() >= MAX_DOMAINS) return;
        DOMAINS.put(snapshot.id(), new Live(snapshot, level.getGameTime()));
    }

    private static void remove(ResourceLocation world, UUID id) {
        if (world.equals(dimension)) DOMAINS.remove(id);
    }

    private static void updateDimension(ResourceLocation world) {
        if (!world.equals(dimension)) {
            DOMAINS.clear();
            GroundRippleRenderer.clear();
            dimension = world;
        }
    }

    public static void clear() {
        DOMAINS.clear();
        dimension = null;
        GroundRippleRenderer.clear();
        renderedDomains = 0;
    }

    /** Snapshot/render counts support focused client checks without exposing mutable state. */
    public static int activeCount() { return DOMAINS.size(); }
    public static int renderedCount() { return renderedDomains; }

    /** Read-only view for {@link SpellDomainAmbience}; the server still owns every add and removal. */
    static Collection<Live> live() { return Collections.unmodifiableCollection(DOMAINS.values()); }

    /** A received snapshot and the local game time it arrived; content effects derive age and remaining from it. */
    public record View(DomainPresentation.Snapshot snapshot, long receivedAt) {
        public float age(long now, float partial) { return snapshot.age() + Math.max(0, now - receivedAt + partial); }
        public float remaining(long now, float partial) { return snapshot.remaining() - Math.max(0, now - receivedAt + partial); }
    }

    /** Read-only copy of the domains this client currently mirrors, for content particle emitters and HUDs. */
    public static List<View> views() {
        List<View> views = new ArrayList<>(DOMAINS.size());
        for (Live live : DOMAINS.values()) views.add(new View(live.snapshot(), live.received()));
        return views;
    }

    /** Common interpolated center for following geometry and content particles. */
    public static Vec3 renderAnchor(DomainPresentation.Snapshot snapshot, float partial) {
        var level = Minecraft.getInstance().level;
        var following = snapshot.state().followingCaster();
        if (level != null && following != null && snapshot.dimension().equals(level.dimension().location())) {
            for (var entity : level.entitiesForRendering()) {
                if (following.equals(entity.getUUID()) && entity.isAlive()) return entity.getPosition(partial);
            }
        }
        return snapshot.anchor();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var level = Minecraft.getInstance().level;
        if (level == null) { clear(); return; }
        updateDimension(level.dimension().location());
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        int budget = 16;
        for (Live live : DOMAINS.values()) {
            var snapshot = live.snapshot();
            var fracture = snapshot.visual().fracture();
            if ((fracture == null && snapshot.visual().ripple() == null) || snapshot.anchor().distanceToSqr(camera) > 48 * 48) continue;
            int age = (int)live.age(level.getGameTime(), 0);
            if (age >= snapshot.age() + snapshot.remaining()) continue;
            if (fracture != null) GroundFractureRenderer.particles(level, fracture, snapshot.visual().seed(), age);
            else GroundRippleRenderer.dust(level, snapshot.visual().ripple(), snapshot.visual().seed(), age);
            if (--budget == 0) break;
        }
    }

    private static RenderType windType(ResourceLocation texture) {
        return WIND_TYPES.computeIfAbsent(texture, key -> RenderType.create("cube_tale_magic_lib_domain_wind",
                DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 8192, false, true,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                        .setTextureState(new RenderStateShard.TextureStateShard(key, false, false))
                        .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false)));
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        renderedDomains = 0;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || DOMAINS.isEmpty()) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        long now = minecraft.level.getGameTime();
        Vec3 camera = event.getCamera().getPosition();
        Map<ResourceLocation, List<Live>> byTexture = new HashMap<>();
        Map<UUID, Vec3> anchors = new HashMap<>();
        List<Live> visible = new ArrayList<>();
        for (Live live : DOMAINS.values()) {
            var snapshot = live.snapshot();
            if ((snapshot.visual().argb() >>> 24) == 0) continue;
            if (live.remaining(now, partial) <= 0 || !snapshot.dimension().equals(minecraft.level.dimension().location())) continue;
            Vec3 anchor = renderAnchor(snapshot, partial);
            var bounds = snapshot.volume().bounds(anchor)
                    .expandTowards(0, Math.max(0, MAX_WIND_HEIGHT - snapshot.volume().height()), 0).inflate(0.5);
            if (bounds.distanceToSqr(camera) > RANGE_SQUARED || !event.getFrustum().isVisible(bounds)) continue;
            if (snapshot.visual().ripple() != null) {
                if (live.age(now, partial) < live.duration()) GroundRippleRenderer.draw(event.getPoseStack(), camera, minecraft.level,
                        snapshot.visual().ripple(), snapshot.visual().seed(), live.age(now, partial));
                renderedDomains++;
                continue;
            }
            if (snapshot.visual().fracture() != null) {
                GroundFractureRenderer.draw(event.getPoseStack(), camera, minecraft.level, snapshot.visual().fracture(), snapshot.visual().seed(),
                        live.age(now, partial), live.remaining(now, partial));
                renderedDomains++;
                continue;
            }
            visible.add(live);
            anchors.put(snapshot.id(), anchor);
            byTexture.computeIfAbsent(snapshot.visual().texture(), ignored -> new ArrayList<>()).add(live);
        }
        if (visible.isEmpty()) return;
        renderedDomains += visible.size();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        for (var group : byTexture.entrySet()) {
            RenderType type = windType(group.getKey());
            VertexConsumer consumer = buffers.getBuffer(type);
            for (Live live : group.getValue()) drawWind(consumer, pose.last().pose(), live, now, partial,
                    anchors.get(live.snapshot().id()));
            buffers.endBatch(type);
        }
        VertexConsumer strips = buffers.getBuffer(BOUNDARY_STRIP_TYPE);
        for (Live live : visible) drawBoundaryStrips(strips, pose.last().pose(), live, now, partial,
                anchors.get(live.snapshot().id()));
        buffers.endBatch(BOUNDARY_STRIP_TYPE);
        for (Live live : visible) {
            var snapshot = live.snapshot();
            if (!snapshot.visual().runes()) continue;
            float ticks = live.age(now, partial);
            double runeTravel = live.runeTravel(now, partial);
            float fade = fade(live, now, partial);
            int color = withAlpha(snapshot.visual().argb(), fade);
            pose.pushPose();
            Vec3 anchor = anchors.get(snapshot.id());
            pose.translate(anchor.x, anchor.y + 0.045, anchor.z);
            // Two parallel script paths follow the square itself, rather than replacing it with circular ornaments.
            for (int ring = 0; ring < 2; ring++) {
                SpellVolume path = inset(snapshot.volume(), ring == 0 ? 0.08 : 0.34);
                RuneScriptRenderer.drawBoundary(pose, buffers, minecraft.font, path,
                        snapshot.visual().seed() + ring * 31, ticks,
                        runeTravel * (ring == 0 ? 0.022 : -0.018), 0.03125f, color);
            }
            pose.popPose();
        }
        RuneScriptRenderer.endBoundaryBatch(buffers);
        pose.popPose();
    }

    private static SpellVolume inset(SpellVolume volume, double amount) {
        return volume.shape() == SpellVolume.Shape.BOX
                ? SpellVolume.box(Math.max(0.2, volume.width() - amount * 2), Math.max(0.2, volume.depth() - amount * 2), volume.height())
                : SpellVolume.cylinder(Math.max(0.1, volume.width() / 2 - amount), volume.height());
    }

    private static float fade(Live live, long now, float partial) {
        return Math.min(1, Math.min((live.age(now, partial) + 1) / 6, live.remaining(now, partial) / 10));
    }

    private static int withAlpha(int argb, float scale) {
        return Math.clamp(Math.round((argb >>> 24) * scale), 0, 255) << 24 | argb & 0xFFFFFF;
    }

    /** Stable per-index locations do not jump when another arc joins the pattern. */
    private static double distribution(int index, double step) {
        double value = index * step;
        return value - Math.floor(value);
    }

    private static float appearance(int index, int initial, int maximum, double progress) {
        if (index < initial) return 1;
        double alpha = Math.clamp(progress * (maximum - initial) - (index - initial), 0, 1);
        return (float) (alpha * alpha * (3 - 2 * alpha));
    }

    /** Single-surface arcs grow denser and spread vertically; the texture keeps its one-pixel stroke. */
    private static void drawWind(VertexConsumer consumer, Matrix4f matrix, Live live, long now, float partial, Vec3 anchor) {
        var snapshot = live.snapshot();
        SpellVolume volume = snapshot.volume();
        double perimeter = volume.perimeter();
        double length = Math.min(WIND_LENGTH, perimeter * 0.31);
        float age = live.age(now, partial);
        double progress = live.progress(now, partial);
        float fade = fade(live, now, partial) * 0.8f;
        double seed = Math.floorMod(snapshot.visual().seed(), 1000) / 1000.0;
        int segments = 16;
        for (int ribbon = 0; ribbon < MAX_WIND_RIBBONS; ribbon++) {
            int color = withAlpha(snapshot.visual().argb(), fade
                    * appearance(ribbon, INITIAL_WIND_RIBBONS, MAX_WIND_RIBBONS, progress));
            if ((color >>> 24) == 0) continue;
            double start = (seed + distribution(ribbon, 0.61803398875)) * perimeter
                    + age * (0.08 + (ribbon % 4) * 0.008);
            // Opaque texture rows 4..12 remain below 3 blocks, independent of gameplay height.
            double height = 0.10 + distribution(ribbon + 1, 0.75487766625) * (0.20 + 1.90 * progress);
            for (int segment = 0; segment < segments; segment++) {
                double u0 = (double) segment / segments, u1 = (double) (segment + 1) / segments;
                drawWindSegment(consumer, matrix, volume, anchor, start, length, height, age, ribbon, color, u0, u1);
            }
        }
    }

    private static void drawWindSegment(VertexConsumer consumer, Matrix4f matrix, SpellVolume volume, Vec3 anchor,
                                        double start, double length, double height, float age, int ribbon, int color,
                                        double u0, double u1) {
        double fromDistance = start + length * u0;
        double toDistance = start + length * u1;
        if (volume.shape() == SpellVolume.Shape.BOX) {
            // Split at exact corners so even a moving arc follows the square, without cutting diagonally across it.
            double perimeter = volume.perimeter();
            double wrapped = fromDistance - Math.floor(fromDistance / perimeter) * perimeter;
            double after = wrapped + 1.0e-7;
            double corner = after < volume.width() ? volume.width()
                    : after < volume.width() + volume.depth() ? volume.width() + volume.depth()
                    : after < volume.width() * 2 + volume.depth() ? volume.width() * 2 + volume.depth()
                    : perimeter;
            double distanceToCorner = corner - wrapped;
            if (distanceToCorner > 1.0e-7 && fromDistance + distanceToCorner < toDistance - 1.0e-7) {
                double split = u0 + distanceToCorner / length;
                drawWindSegment(consumer, matrix, volume, anchor, start, length, height, age, ribbon, color, u0, split);
                drawWindSegment(consumer, matrix, volume, anchor, start, length, height, age, ribbon, color, split, u1);
                return;
            }
        }
        Vec3 from = windPoint(volume, anchor, fromDistance, height, age, ribbon);
        Vec3 to = windPoint(volume, anchor, toDistance, height, age, ribbon);
        vertex(consumer, matrix, from, color, (float) u0, 1);
        vertex(consumer, matrix, to, color, (float) u1, 1);
        vertex(consumer, matrix, to.add(0, WIND_SURFACE_HEIGHT, 0), color, (float) u1, 0);
        vertex(consumer, matrix, from.add(0, WIND_SURFACE_HEIGHT, 0), color, (float) u0, 0);
    }

    private static Vec3 windPoint(SpellVolume volume, Vec3 anchor, double distance, double height, float age, int ribbon) {
        // Small outward lift and smooth bob leave the actual target/containment geometry untouched.
        Vec3 offset = volume.boundary(distance).offset();
        Vec3 outward = new Vec3(offset.x, 0, offset.z).normalize().scale(0.035);
        return anchor.add(offset).add(outward).add(0, height + 0.025 * Math.sin(distance * 1.3 - age * 0.08 + ribbon), 0);
    }

    /** Broken strokes stand upright on the perimeter, growing denser and spreading upward with the arcs. */
    private static void drawBoundaryStrips(VertexConsumer consumer, Matrix4f matrix, Live live, long now, float partial,
                                           Vec3 center) {
        var snapshot = live.snapshot();
        SpellVolume volume = snapshot.volume();
        double perimeter = volume.perimeter();
        double slot = perimeter / INITIAL_BOUNDARY_STRIPS;
        double seed = Math.floorMod(snapshot.visual().seed(), 1000) / 1000.0;
        float age = live.age(now, partial);
        double progress = live.progress(now, partial);
        // The content's alpha of 176 becomes 88/255 (~35%), with the same lifecycle fade as the arcs.
        float fade = fade(live, now, partial) * 0.5f;
        for (int strip = 0; strip < MAX_BOUNDARY_STRIPS; strip++) {
            int color = withAlpha(snapshot.visual().argb(), fade
                    * appearance(strip, INITIAL_BOUNDARY_STRIPS, MAX_BOUNDARY_STRIPS, progress));
            if ((color >>> 24) == 0) continue;
            // Fixed per-index phases keep established strokes stable as new strokes fade in.
            double start = (seed + distribution(strip, 0.61803398875)) * perimeter + age * 0.10;
            double length = slot * (0.50 + (strip % 4) * 0.09);
            double height = 0.16 + distribution(strip + 1, 0.75487766625) * (0.14 + 2.57 * progress)
                    + 0.015 * Math.sin(age * 0.07 + strip);
            Vec3 anchor = center.add(0, height, 0);
            int segments = volume.shape() == SpellVolume.Shape.BOX ? 1 : 8;
            for (int segment = 0; segment < segments; segment++) {
                double from = start + length * segment / segments;
                double to = start + length * (segment + 1) / segments;
                drawBoundaryStripSegment(consumer, matrix, volume, anchor, from, to, color);
            }
        }
    }

    private static void drawBoundaryStripSegment(VertexConsumer consumer, Matrix4f matrix, SpellVolume volume,
                                                 Vec3 anchor, double from, double to, int color) {
        if (volume.shape() == SpellVolume.Shape.BOX) {
            double perimeter = volume.perimeter();
            double wrapped = from - Math.floor(from / perimeter) * perimeter;
            double after = wrapped + 1.0e-7;
            double corner = after < volume.width() ? volume.width()
                    : after < volume.width() + volume.depth() ? volume.width() + volume.depth()
                    : after < volume.width() * 2 + volume.depth() ? volume.width() * 2 + volume.depth()
                    : perimeter;
            double split = from + corner - wrapped;
            if (split > from + 1.0e-7 && split < to - 1.0e-7) {
                drawBoundaryStripSegment(consumer, matrix, volume, anchor, from, split, color);
                drawBoundaryStripSegment(consumer, matrix, volume, anchor, split, to, color);
                return;
            }
        }
        // A side-facing surface is exactly one Minecraft pixel tall; no horizontal cap or radial thickness.
        Vec3 fromPoint = anchor.add(volume.boundary(from).offset());
        Vec3 toPoint = anchor.add(volume.boundary(to).offset());
        colorVertex(consumer, matrix, fromPoint, color);
        colorVertex(consumer, matrix, toPoint, color);
        colorVertex(consumer, matrix, toPoint.add(0, PIXEL, 0), color);
        colorVertex(consumer, matrix, fromPoint.add(0, PIXEL, 0), color);
    }

    private static void colorVertex(VertexConsumer consumer, Matrix4f matrix, Vec3 point, int argb) {
        consumer.addVertex(matrix, (float) point.x, (float) point.y, (float) point.z).setColor(argb);
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, Vec3 point, int argb, float u, float v) {
        consumer.addVertex(matrix, (float) point.x, (float) point.y, (float) point.z).setColor(argb).setUv(u, v);
    }
}
