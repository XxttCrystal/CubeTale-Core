package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellIndicator;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetSelector;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellVolume;
import java.io.IOException;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * MOBA-style area indicators and target locks. Every primitive is a glowing stroke or a soft area drawn with the
 * {@code spell_indicator} GLSL program: the UV carries the stroke profile so the shader produces a crisp core and halo.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class SpellIndicatorRenderer {
    private static final int LOCK_COLOR = SpellIndicator.LOCK_BLUE;
    private static final float GROUND_OFFSET = 0.03f;
    private static final float STROKE = 0.06f;
    private static final int SEGMENTS = 64;
    @Nullable
    private static ShaderInstance shader;
    private static final RenderType TYPE = RenderType.create("cube_tale_magic_lib_spell_indicator",
            DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 8192, false, true,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(() -> shader))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setLayeringState(RenderStateShard.VIEW_OFFSET_Z_LAYERING)
                    .createCompositeState(false));

    private SpellIndicatorRenderer() {}

    /** The loaded {@code spell_indicator} program, or {@code null} before resources load. Shared with GUI strokes. */
    @Nullable
    static ShaderInstance shader() { return shader; }

    @SubscribeEvent
    public static void registerShader(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "spell_indicator"),
                DefaultVertexFormat.POSITION_TEX_COLOR), loaded -> shader = loaded);
    }

    @SubscribeEvent
    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || shader == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        var preview = SpellPreviewClient.current().orElse(null);
        if (preview == null && ClientSpellState.markers().isEmpty() && ClientSpellState.flashes().isEmpty()) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        long time = minecraft.level.getGameTime();
        float seconds = (time % 24000 + partial) / 20f;
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        shader.safeGetUniform("IndicatorTime").set(seconds);
        VertexConsumer consumer = buffers.getBuffer(TYPE);
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        Draw draw = new Draw(consumer, pose.last().pose(), camera);
        if (preview != null) {
            var caster = minecraft.player;
            Vec3 target = targetPoint(minecraft, preview.target(), caster, partial);
            for (var indicator : preview.spell().targetRule(caster, preview.formIndex()).indicators()) {
                if (target == null && (indicator.anchor() == SpellIndicator.Anchor.TARGET
                        || indicator.shape() == SpellIndicator.Shape.TETHER || indicator.shape() == SpellIndicator.Shape.PATH)) continue;
                indicator(draw, indicator, indicator.anchor() == SpellIndicator.Anchor.TARGET ? target : caster.getPosition(partial),
                        caster, target, Mth.lerp(partial, caster.yHeadRotO, caster.getYHeadRot()), 1, partial);
            }
            for (var placed : preview.areas()) {
                indicator(draw, placed.indicator(), placed.feet(), caster, target,
                        caster.getYRot(), 1, partial);
            }
            if (preview.target() instanceof SpellTarget.EntityTarget && target != null) lockRing(draw, target, seconds);
        }
        for (var marker : ClientSpellState.markers()) {
            Entity caster = minecraft.level.getEntity(marker.entityId());
            if (caster instanceof LivingEntity living && TargetSelector.lockBlocked(living, marker.target())) continue;
            if (caster == null || caster.distanceToSqr(camera) > 96 * 96) continue;
            float ratio = caster == minecraft.player && SpellClientConfig.showDefaultIndicators()
                    ? 1 : (float) marker.ratioAt(time, partial);
            Vec3 feet = caster.getPosition(partial);
            Vec3 target = marker.aimPoint().orElseGet(() -> targetPoint(minecraft, marker.target(), caster, partial));
            float yaw = marker.aimPoint().isPresent() ? marker.aimYaw()
                    : caster instanceof LivingEntity living ? Mth.lerp(partial, living.yHeadRotO, living.yHeadRot) : caster.getYRot();
            var rule = caster instanceof LivingEntity living ? marker.spell().targetRule(living, marker.formIndex())
                    : marker.spell().targetRule(marker.formIndex());
            for (SpellIndicator indicator : rule.indicators()) {
                Vec3 anchor = indicator.anchor() == SpellIndicator.Anchor.TARGET && target != null ? target : feet;
                indicator(draw, indicator, anchor, caster, target, yaw, ratio, partial);
            }
            if (marker.target() instanceof SpellTarget.EntityTarget && target != null) lockRing(draw, target, seconds);
        }
        for (var flash : ClientSpellState.flashes()) {
            Entity caster = minecraft.level.getEntity(flash.entityId());
            if (caster == null || flash.feet().distanceToSqr(camera) > 96 * 96) continue;
            float alpha = flash.alphaAt(time, partial);
            if (alpha <= 0) continue;
            Vec3 target = flash.aimPoint().orElseGet(() -> targetPoint(minecraft, flash.target(), caster, partial));
            for (SpellIndicator indicator : flash.spell().targetRule(flash.formIndex()).indicators()) {
                if (target == null && (indicator.shape() == SpellIndicator.Shape.TETHER
                        || indicator.shape() == SpellIndicator.Shape.PATH || indicator.anchor() == SpellIndicator.Anchor.TARGET)) continue;
                int argb = indicator.argb();
                int faded = Math.round((argb >>> 24) * alpha) << 24 | (argb & 0xFFFFFF);
                indicator(draw, indicator.withColor(faded),
                        indicator.anchor() == SpellIndicator.Anchor.TARGET ? target : flash.feet(), caster, target, flash.yaw(), 1, partial);
            }
        }
        pose.popPose();
        buffers.endBatch(TYPE);
    }

    @Nullable
    private static Vec3 targetPoint(Minecraft minecraft, SpellTarget target, Entity caster, float partial) {
        if (target instanceof SpellTarget.Self) return caster.getPosition(partial);
        if (target instanceof SpellTarget.EntityTarget entityTarget) {
            Entity entity = entityTarget.resolve(minecraft.level);
            return entity == null ? null : entity.getPosition(partial);
        }
        return target.position(minecraft.level).orElse(null);
    }

    private static void indicator(Draw draw, SpellIndicator indicator, Vec3 anchor, Entity caster, @Nullable Vec3 target,
                                  float yawDegrees, float ratio, float partial) {
        int color = indicator.argb();
        float y = (float) anchor.y + GROUND_OFFSET;
        double yaw = Math.toRadians(-yawDegrees);
        float r = indicator.radius();
        switch (indicator.shape()) {
            case CIRCLE -> {
                draw.area(anchor, y, r * ratio, 0, Math.PI * 2, color);
                draw.arc(anchor, y, r, 0, Math.PI * 2, STROKE, color);
            }
            case RING -> draw.arc(anchor, y, r, 0, Math.PI * 2, STROKE, color);
            case SPHERE -> draw.sphere(anchor, r, ratio, seconds(caster), color);
            case VOLUME -> {
                if (indicator.volume() != null) draw.volume(anchor, indicator.volume(), ratio, color);
            }
            case CONE -> {
                double half = Math.toRadians(indicator.width() / 2);
                draw.area(anchor, y, r * ratio, yaw - half, yaw + half, color);
                draw.arc(anchor, y, r, yaw - half, yaw + half, STROKE, color);
                draw.ground(anchor, polar(anchor, r, yaw - half), y, STROKE, color);
                draw.ground(anchor, polar(anchor, r, yaw + half), y, STROKE, color);
            }
            case LINE -> {
                Vec3 forward = new Vec3(Math.sin(yaw), 0, Math.cos(yaw));
                Vec3 side = new Vec3(forward.z, 0, -forward.x).scale(indicator.width() / 2);
                Vec3 end = anchor.add(forward.scale(r)), filled = anchor.add(forward.scale(r * ratio));
                draw.strip(anchor, filled, side, y, color);
                draw.ground(anchor.add(side), end.add(side), y, STROKE, color);
                draw.ground(anchor.subtract(side), end.subtract(side), y, STROKE, color);
                draw.ground(end.add(side), end.subtract(side), y, STROKE, color);
            }
            case TETHER -> {
                if (target == null) return;
                Vec3 eye = caster.getEyePosition(partial).add(0, -0.45, 0);
                Vec3 to = target.add(0, 0.6, 0);
                // Start ahead of the caster so the line never covers a first-person view.
                Vec3 from = eye.add(to.subtract(eye).normalize().scale(Math.min(1.6, to.distanceTo(eye) * 0.35)));
                draw.beam(from, to, Math.max(0.01f, indicator.width()), color);
            }
            case PATH -> {
                if (target == null) return;
                draw.path(anchor, target, caster.getBbWidth() + 2 * indicator.width(), yaw, color);
            }
        }
    }

    private static float seconds(Entity caster) {
        return (caster.level().getGameTime() % 24000) / 20f;
    }

    /** Four rotating arcs around a locked entity. */
    private static void lockRing(Draw draw, Vec3 feet, float seconds) {
        float y = (float) feet.y + GROUND_OFFSET + 0.004f;
        double spin = seconds * 1.6;
        for (int i = 0; i < 4; i++) {
            double base = spin + i * Math.PI / 2;
            draw.arc(feet, y, 0.68f, base - 0.5, base + 0.5, STROKE * 1.1f, LOCK_COLOR);
        }
        draw.arc(feet, y, 0.5f, 0, Math.PI * 2, STROKE * 0.6f, (LOCK_COLOR & 0xFFFFFF) | 0x90000000);
    }

    private static Vec3 polar(Vec3 centre, double radius, double angle) {
        return new Vec3(centre.x + Math.sin(angle) * radius, centre.y, centre.z + Math.cos(angle) * radius);
    }

    /** Geometry emitter. Strokes are 3x their visual width: the outer two thirds are shader halo. */
    private record Draw(VertexConsumer consumer, Matrix4f matrix, Vec3 camera) {
        /** Feet-level edges follow the same 3D segment used by movement, damage and afterimages. */
        void path(Vec3 start, Vec3 end, float bodyWidth, double yaw, int argb) {
            Vec3 delta = end.subtract(start);
            double length = delta.length();
            if (length < 1e-3) return;
            Vec3 forward = delta.scale(1 / length);
            Vec3 side = new Vec3(forward.z, 0, -forward.x);
            if (side.lengthSqr() < 1e-6) side = new Vec3(Math.cos(yaw), 0, -Math.sin(yaw));
            side = side.normalize().scale(bodyWidth / 2);
            Vec3 from = start.add(0, GROUND_OFFSET, 0), to = end.add(0, GROUND_OFFSET, 0);
            beam(from.add(side), to.add(side), STROKE * 0.7f, argb);
            beam(from.subtract(side), to.subtract(side), STROKE * 0.7f, argb);
            // Even spacing with a hard ceiling keeps long movement previews bounded.
            int arrows = Math.min(128, Math.max(1, (int) Math.ceil(length / 1.5)));
            double arrowLength = Math.min(0.4, length / (arrows + 1) * 0.65);
            for (int i = 1; i <= arrows; i++) {
                Vec3 tip = from.lerp(to, (double) i / (arrows + 1));
                Vec3 back = tip.subtract(forward.scale(arrowLength));
                beam(back.add(side.scale(0.7)), tip, STROKE * 0.65f, argb);
                beam(back.subtract(side.scale(0.7)), tip, STROKE * 0.65f, argb);
            }
        }

        void vertex(double x, double y, double z, int argb, float u, float v) {
            consumer.addVertex(matrix, (float) x, (float) y, (float) z).setColor(argb).setUv(u, v);
        }

        void arc(Vec3 centre, float y, float radius, double from, double to, float width, int argb) {
            float half = width * 1.5f;
            float inner = Math.max(0, radius - half), outer = radius + half;
            int steps = Math.max(6, (int) Math.ceil(SEGMENTS * (to - from) / (Math.PI * 2)));
            for (int i = 0; i < steps; i++) {
                double a0 = from + (to - from) * i / steps, a1 = from + (to - from) * (i + 1) / steps;
                Vec3 i0 = polar(centre, inner, a0), o0 = polar(centre, outer, a0), o1 = polar(centre, outer, a1), i1 = polar(centre, inner, a1);
                vertex(i0.x, y, i0.z, argb, -1, 0);
                vertex(o0.x, y, o0.z, argb, 1, 0);
                vertex(o1.x, y, o1.z, argb, 1, 0);
                vertex(i1.x, y, i1.z, argb, -1, 0);
            }
        }

        /** Full true-size bottom/top boundaries, sparse uprights and a translucent progress fill. */
        void volume(Vec3 anchor, SpellVolume volume, float progress, int argb) {
            int steps = volume.shape() == SpellVolume.Shape.BOX ? 4 : SEGMENTS;
            double perimeter = volume.perimeter();
            double bottom = anchor.y + GROUND_OFFSET;
            double top = anchor.y + volume.height();
            double filled = bottom + (top - bottom) * Mth.clamp(progress, 0, 1);
            int fillColor = Math.round((argb >>> 24) * 0.14f) << 24 | argb & 0xFFFFFF;
            for (int index = 0; index < steps; index++) {
                // Box sides may differ in length; sample corners explicitly instead of quarter-perimeter.
                Vec3 from = volumePoint(volume, anchor, index, steps, perimeter);
                Vec3 to = volumePoint(volume, anchor, index + 1, steps, perimeter);
                ground(from, to, (float) bottom, STROKE, argb);
                ground(from, to, (float) top, STROKE * 0.8f, argb);
                if (steps == 4 || index % (SEGMENTS / 4) == 0)
                    beam(new Vec3(from.x, bottom, from.z), new Vec3(from.x, top, from.z), STROKE * 0.7f, argb);
                if (filled > bottom + 1e-4) {
                    vertex(from.x, bottom, from.z, fillColor, 1, 1);
                    vertex(to.x, bottom, to.z, fillColor, 1, 1);
                    vertex(to.x, filled, to.z, fillColor, 1, 1);
                    vertex(from.x, filled, from.z, fillColor, 1, 1);
                    if (progress < 0.99f) ground(from, to, (float) filled, STROKE * 0.45f, argb);
                }
            }
            if (volume.shape() == SpellVolume.Shape.CYLINDER) {
                area(anchor, (float) bottom, (float) (volume.width() / 2 * Mth.clamp(progress, 0, 1)),
                        0, Math.PI * 2, fillColor);
            } else {
                double halfDepth = volume.depth() / 2;
                Vec3 side = new Vec3(volume.width() / 2 * Mth.clamp(progress, 0, 1), 0, 0);
                strip(anchor.add(0, 0, -halfDepth), anchor.add(0, 0, halfDepth), side, (float) bottom, fillColor);
            }
        }

        private Vec3 volumePoint(SpellVolume volume, Vec3 anchor, int index, int steps, double perimeter) {
            if (volume.shape() == SpellVolume.Shape.BOX) {
                int corner = Math.floorMod(index, 4);
                return anchor.add((corner == 0 || corner == 3 ? -1 : 1) * volume.width() / 2, 0,
                        (corner < 2 ? -1 : 1) * volume.depth() / 2);
            }
            return anchor.add(volume.boundary(perimeter * index / steps).offset());
        }

        /**
         * Sphere boundary in four layers, so the volume reads at a glance without a wireframe cage: a translucent
         * Fresnel shell (clear facing the camera, glowing at the edge), the true perspective silhouette as one bright
         * outline, the equator on the ground with a fill growing with chant progress {@code ratio}, and a faint
         * latitude rising over the upper half. Parts below the surface are hidden by the terrain depth test.
         */
        void sphere(Vec3 centre, float radius, float ratio, float seconds, int argb) {
            if (radius <= 1e-3) return;
            int alpha = argb >>> 24, rgb = argb & 0xFFFFFF;
            shell(centre, radius, (Math.round(alpha * 0.9f) << 24) | rgb);
            Vec3 toCamera = camera.subtract(centre);
            double distance = toCamera.length();
            if (distance > radius * 1.02) {
                // Tangent circle seen from the camera: closer than the centre and slightly smaller than the radius.
                Vec3 axis = toCamera.scale(1 / distance);
                double k = radius / distance;
                Vec3 u = axis.cross(new Vec3(0, 1, 0));
                if (u.lengthSqr() < 1e-6) u = axis.cross(new Vec3(1, 0, 0));
                u = u.normalize();
                Vec3 v = axis.cross(u).normalize();
                spaceCircle(centre.add(axis.scale(radius * k)), u, v, (float) (radius * Math.sqrt(1 - k * k)), STROKE, argb);
            }
            float y = (float) centre.y + GROUND_OFFSET;
            area(centre, y, radius * Mth.clamp(ratio, 0, 1), 0, Math.PI * 2, (Math.round(alpha * 0.55f) << 24) | rgb);
            arc(centre, y, radius, 0, Math.PI * 2, STROKE, argb);
            double rise = (seconds * 0.45) % 1;
            float scanAlpha = (float) (0.55 * Math.sin(Math.PI * rise));
            double height = radius * rise;
            spaceCircle(centre.add(0, height, 0), new Vec3(1, 0, 0), new Vec3(0, 0, 1),
                    (float) Math.sqrt(Math.max(0, radius * radius - height * height)), STROKE * 0.7f,
                    (Math.round(alpha * scanAlpha) << 24) | rgb);
        }

        /** Latitude/longitude mesh; UV carries the rim factor and height for the shell branch of the shader. */
        void shell(Vec3 centre, float radius, int argb) {
            int stacks = Mth.clamp(Math.round(radius * 2.5f), 10, 24), slices = stacks * 2;
            Vec3[][] normal = new Vec3[stacks + 1][slices + 1];
            for (int i = 0; i <= stacks; i++) {
                double phi = Math.PI * i / stacks, ring = Math.sin(phi), height = -Math.cos(phi);
                for (int j = 0; j <= slices; j++) {
                    double theta = Math.PI * 2 * j / slices;
                    normal[i][j] = new Vec3(Math.cos(theta) * ring, height, Math.sin(theta) * ring);
                }
            }
            for (int i = 0; i < stacks; i++)
                for (int j = 0; j < slices; j++) {
                    shellVertex(centre, radius, normal[i][j], argb);
                    shellVertex(centre, radius, normal[i][j + 1], argb);
                    shellVertex(centre, radius, normal[i + 1][j + 1], argb);
                    shellVertex(centre, radius, normal[i + 1][j], argb);
                }
        }

        private void shellVertex(Vec3 centre, float radius, Vec3 normal, int argb) {
            Vec3 point = centre.add(normal.scale(radius));
            Vec3 view = camera.subtract(point);
            double length = view.length();
            float rim = length < 1e-6 ? 1 : (float) (1 - Math.abs(normal.dot(view) / length));
            vertex(point.x, point.y, point.z, argb, rim, 2 + (float) (normal.y + 1) / 2);
        }

        /** Circle in the plane spanned by two orthogonal unit vectors; each stroke faces the camera. */
        void spaceCircle(Vec3 centre, Vec3 u, Vec3 v, float radius, float width, int argb) {
            if (radius <= 1e-3 || (argb >>> 24) == 0) return;
            int segments = Mth.clamp(Math.round(radius * 12), 24, 96);
            Vec3 previous = centre.add(u.scale(radius));
            for (int i = 1; i <= segments; i++) {
                double angle = Math.PI * 2 * i / segments;
                Vec3 next = centre.add(u.scale(Math.cos(angle) * radius)).add(v.scale(Math.sin(angle) * radius));
                beam(previous, next, width, argb);
                previous = next;
            }
        }

        void area(Vec3 centre, float y, float radius, double from, double to, int argb) {
            if (radius <= 1e-3) return;
            int steps = Math.max(6, (int) Math.ceil(SEGMENTS * (to - from) / (Math.PI * 2)));
            for (int i = 0; i < steps; i++) {
                double a0 = from + (to - from) * i / steps, a1 = from + (to - from) * (i + 1) / steps;
                Vec3 p0 = polar(centre, radius, a0), p1 = polar(centre, radius, a1);
                vertex(centre.x, y, centre.z, argb, 0, 1);
                vertex(p0.x, y, p0.z, argb, 1, 1);
                vertex(p1.x, y, p1.z, argb, 1, 1);
                vertex(centre.x, y, centre.z, argb, 0, 1);
            }
        }

        /** Filled rectangle from {@code start} to {@code end}; brightness rises towards the far end. */
        void strip(Vec3 start, Vec3 end, Vec3 side, float y, int argb) {
            if (start.distanceToSqr(end) < 1e-6) return;
            vertex(start.x - side.x, y, start.z - side.z, argb, 0, 1);
            vertex(start.x + side.x, y, start.z + side.z, argb, 0, 1);
            vertex(end.x + side.x, y, end.z + side.z, argb, 1, 1);
            vertex(end.x - side.x, y, end.z - side.z, argb, 1, 1);
        }

        /** Stroke lying on the ground between two points. */
        void ground(Vec3 a, Vec3 b, float y, float width, int argb) {
            Vec3 axis = new Vec3(b.x - a.x, 0, b.z - a.z);
            if (axis.lengthSqr() < 1e-6) return;
            Vec3 side = new Vec3(axis.z, 0, -axis.x).normalize().scale(width * 1.5);
            vertex(a.x - side.x, y, a.z - side.z, argb, -1, 0);
            vertex(a.x + side.x, y, a.z + side.z, argb, 1, 0);
            vertex(b.x + side.x, y, b.z + side.z, argb, 1, 0);
            vertex(b.x - side.x, y, b.z - side.z, argb, -1, 0);
        }

        /** Camera-facing stroke in the air. */
        void beam(Vec3 a, Vec3 b, float width, int argb) {
            Vec3 axis = b.subtract(a);
            if (axis.lengthSqr() < 1e-6) return;
            Vec3 toCamera = camera.subtract(a.add(b).scale(0.5));
            Vec3 side = axis.cross(toCamera);
            if (side.lengthSqr() < 1e-8) side = axis.cross(new Vec3(0, 1, 0));
            if (side.lengthSqr() < 1e-8) return;
            side = side.normalize().scale(width * 1.5);
            vertex(a.x - side.x, a.y - side.y, a.z - side.z, argb, -1, 0);
            vertex(a.x + side.x, a.y + side.y, a.z + side.z, argb, 1, 0);
            vertex(b.x + side.x, b.y + side.y, b.z + side.z, argb, 1, 0);
            vertex(b.x - side.x, b.y - side.y, b.z - side.z, argb, -1, 0);
        }
    }
}
