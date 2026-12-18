package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xxttcrystal.cube_tale_magic_lib.mixin.client.AshCompositeRenderTypeAccess;
import com.xxttcrystal.cube_tale_magic_lib.mixin.client.AshCompositeStateAccess;
import com.xxttcrystal.cube_tale_magic_lib.mixin.client.AshTextureStateAccess;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EnderDragonRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Client-only, immutable snapshots of the entity renderer's actual body geometry, UVs and skin.
 * Captures the current pose once, including player skin layers and slim/wide body shape; replay never
 * changes or retains the entity. The ordinary afterimage excludes equipment, names and shadows; the ash variant
 * captures textured model/equipment streams. The caller owns lifetime/count/distance limits. Each snapshot has
 * a hard vertex limit and no GPU allocation.
 */
public final class EntityAfterimageModel {
    private static final int MAX_VERTICES = 8192;
    private static final VertexConsumer DISCARD = new Sink();

    private EntityAfterimageModel() {}

    /** Opt-in for custom living renderers that emit textured and/or solid-colour model quads. */
    public interface QuadBody {}

    /** Call on the client render/main thread, while the source entity and its renderer still exist. */
    @SuppressWarnings("unchecked")
    public static Optional<Snapshot> capture(LivingEntity entity, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || entity.level() != minecraft.level || entity.isInvisible()) return Optional.empty();
        EntityRenderer<?> source = minecraft.getEntityRenderDispatcher().getRenderer(entity);
        if (!(source instanceof LivingEntityRenderer<?, ?>)) return Optional.empty();
        var renderer = (LivingEntityRenderer<LivingEntity, ?>) source;
        ResourceLocation texture = renderer.getTextureLocation(entity);
        RenderType body = renderer.getModel().renderType(texture);
        Recorder recorder = new Recorder();
        // The normal renderer supplies all rotations, scale, animation and player skin-part visibility.
        // Only its body stream is recorded, so foreign equipment UVs cannot sample the skin texture.
        MultiBufferSource buffers = type -> type == body ? recorder : DISCARD;
        PoseStack pose = new PoseStack();
        Vec3 offset = renderer.getRenderOffset(entity, partialTick);
        pose.translate(offset.x, offset.y, offset.z);
        renderer.render(entity, entity.getYRot(), partialTick, pose, buffers, 0xF000F0);
        List<Vertex> vertices = recorder.finish();
        if (vertices.isEmpty()) return Optional.empty();
        return Optional.of(new Snapshot(vertices, translucent(texture)));
    }

    /**
     * Frozen death geometry, including textured armor, held equipment and skin layers. Only the actual renderer's
     * quad streams are captured. Vanilla dragon body geometry is supported separately; unsupported renderers and
     * wholly invisible models return empty instead of fabricating an entity silhouette.
     */
    @SuppressWarnings("unchecked")
    public static Optional<AshSnapshot> captureAsh(LivingEntity entity, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || entity.level() != minecraft.level || entity.isInvisible()) return Optional.empty();
        EntityRenderer<?> source = minecraft.getEntityRenderDispatcher().getRenderer(entity);
        boolean dragon = source instanceof EnderDragonRenderer;
        boolean custom = source instanceof QuadBody;
        if (!(source instanceof LivingEntityRenderer<?, ?>) && !dragon && !custom) return Optional.empty();
        var renderer = (EntityRenderer<LivingEntity>) source;
        ResourceLocation bodyTexture = renderer.getTextureLocation(entity);
        RenderType dragonBody = dragon ? RenderType.entityCutoutNoCull(bodyTexture) : null;
        Map<RenderType, Recorder> recorders = new LinkedHashMap<>();
        Map<RenderType, ResourceLocation> textures = new LinkedHashMap<>();
        int[] budget = {32768};
        MultiBufferSource buffers = type -> {
            boolean solid = custom && type.format() == DefaultVertexFormat.POSITION_COLOR;
            if (type.mode() != VertexFormat.Mode.QUADS || (dragon && type != dragonBody)
                    || (!solid && type.format() != DefaultVertexFormat.NEW_ENTITY && type.format() != DefaultVertexFormat.BLOCK))
                return DISCARD;
            if (recorders.containsKey(type)) return recorders.get(type);
            if (recorders.size() >= 24 || budget[0] <= 0) return DISCARD;
            Optional<ResourceLocation> texture = solid ? Optional.of(ResourceLocation.withDefaultNamespace("textures/misc/white.png"))
                    : sourceTexture(type);
            if (texture.isEmpty()) return DISCARD;
            Recorder recorder = new Recorder(budget);
            recorders.put(type, recorder);
            textures.put(type, texture.get());
            return recorder;
        };
        PoseStack pose = new PoseStack();
        Vec3 offset = renderer.getRenderOffset(entity, partialTick);
        pose.translate(offset.x, offset.y, offset.z);
        renderer.render(entity, entity.getYRot(), partialTick, pose, buffers, 0xF000F0);
        List<AshPart> parts = new ArrayList<>();
        for (var entry : recorders.entrySet()) {
            List<Vertex> vertices = entry.getValue().finish();
            if (!vertices.isEmpty()) {
                ResourceLocation texture = textures.get(entry.getKey());
                parts.add(new AshPart(new Snapshot(vertices, translucent(texture)), texture));
            }
        }
        return parts.isEmpty() ? Optional.empty() : Optional.of(new AshSnapshot(parts));
    }

    private static Optional<ResourceLocation> sourceTexture(RenderType type) {
        if (!(type instanceof AshCompositeRenderTypeAccess access)) return Optional.empty();
        var state = (AshCompositeStateAccess) (Object) access.cubeMagic$ashState();
        return ((AshTextureStateAccess) state.cubeMagic$ashTextureState()).cubeMagic$ashTexture();
    }

    public record AshPart(Snapshot model, ResourceLocation texture) {}

    /** All parts share the frozen model's coordinate system; there is no reference to the source entity. */
    public static final class AshSnapshot {
        private final List<AshPart> parts;
        private final AABB bounds;
        private final int vertices;

        private AshSnapshot(List<AshPart> parts) {
            this.parts = List.copyOf(parts);
            double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX;
            double maxX = Double.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
            int count = 0;
            for (AshPart part : parts) for (Vertex v : part.model.vertices) {
                minX = Math.min(minX, v.x); minY = Math.min(minY, v.y); minZ = Math.min(minZ, v.z);
                maxX = Math.max(maxX, v.x); maxY = Math.max(maxY, v.y); maxZ = Math.max(maxZ, v.z);
                count++;
            }
            bounds = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
            vertices = count;
        }

        public List<AshPart> parts() { return parts; }
        public AABB bounds() { return bounds; }
        public int vertexCount() { return vertices; }

        /** Samples an actual captured quad, so drifting ash comes from the frozen body and equipment. */
        public Vec3 surfacePoint(RandomSource random) {
            int quad = random.nextInt(vertices / 4);
            for (AshPart part : parts) {
                int count = part.model.vertices.size() / 4;
                if (quad >= count) { quad -= count; continue; }
                int i = quad * 4;
                Vertex a = part.model.vertices.get(i), b = part.model.vertices.get(i + 1);
                Vertex c = part.model.vertices.get(i + 2), d = part.model.vertices.get(i + 3);
                double u = random.nextDouble(), v = random.nextDouble();
                return new Vec3((a.x * (1-u) + b.x*u) * (1-v) + (d.x*(1-u)+c.x*u)*v,
                        (a.y*(1-u)+b.y*u)*(1-v)+(d.y*(1-u)+c.y*u)*v,
                        (a.z*(1-u)+b.z*u)*(1-v)+(d.z*(1-u)+c.z*u)*v);
            }
            return bounds.getCenter();
        }
    }

    private static RenderType translucent(ResourceLocation texture) {
        return RenderType.create("cube_tale_magic_lib_entity_afterimage", DefaultVertexFormat.POSITION_TEX_COLOR,
                VertexFormat.Mode.QUADS, 8192, false, true, RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                        .setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
                        .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false));
    }

    private record Vertex(float x, float y, float z, float u, float v, int red, int green, int blue, int alpha) {}

    public static final class Snapshot {
        private final List<Vertex> vertices;
        private final RenderType renderType;

        private Snapshot(List<Vertex> vertices, RenderType renderType) {
            this.vertices = List.copyOf(vertices);
            this.renderType = renderType;
        }

        public int vertexCount() { return vertices.size(); }
        public RenderType renderType() { return renderType; }

        /** Camera-relative origin, as doubles, preserves the frozen body far from the world origin. */
        public void draw(VertexConsumer consumer, Matrix4f matrix, Vec3 relativeOrigin, int tint, float opacity) {
            float alpha = Math.clamp(opacity, 0, 1);
            int red = tint >> 16 & 255, green = tint >> 8 & 255, blue = tint & 255;
            for (Vertex vertex : vertices) {
                consumer.addVertex(matrix, (float) (relativeOrigin.x + vertex.x),
                                (float) (relativeOrigin.y + vertex.y), (float) (relativeOrigin.z + vertex.z))
                        .setUv(vertex.u, vertex.v).setColor(vertex.red * red / 255,
                                vertex.green * green / 255, vertex.blue * blue / 255, Math.round(vertex.alpha * alpha));
            }
        }
    }

    private static class Sink implements VertexConsumer {
        @Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }

    private static final class Recorder extends Sink {
        private final List<Vertex> vertices = new ArrayList<>();
        private final int[] budget;

        Recorder() { this(new int[]{MAX_VERTICES}); }
        Recorder(int[] budget) { this.budget = budget; }
        private boolean pending;
        private float x, y, z, u, v;
        private int red = 255, green = 255, blue = 255, alpha = 255;

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            flush();
            this.x = x; this.y = y; this.z = z;
            u = v = 0;
            red = green = blue = alpha = 255;
            pending = budget[0] > 0 && Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z);
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) {
            red = r; green = g; blue = b; alpha = a;
            return this;
        }

        @Override public VertexConsumer setUv(float u, float v) { this.u = u; this.v = v; return this; }

        private void flush() {
            if (pending && budget[0] > 0) {
                vertices.add(new Vertex(x, y, z, u, v, red, green, blue, alpha));
                budget[0]--;
            }
            pending = false;
        }

        private List<Vertex> finish() {
            flush();
            // A truncated custom model must still consist of complete quads.
            return vertices.subList(0, vertices.size() / 4 * 4);
        }
    }
}
