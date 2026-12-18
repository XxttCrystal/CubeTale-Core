package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ShockShell;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Renders configurable luminous spherical shells; shells never participate in gameplay collision. */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class ShockShellRenderer {
    public static final int MAX_SHELLS = 64;
    private static final int LATITUDE_SEGMENTS = 12, LONGITUDE_SEGMENTS = 24;
    private static final RenderType SHELL = RenderType.create(CubeTaleMagicLib.MOD_ID + "_shock_shell",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 32768, false, true,
            RenderType.CompositeState.builder().setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL).setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE).createCompositeState(false));
    private static final ArrayDeque<Live> SHELLS = new ArrayDeque<>();
    private static ClientLevel scene;

    private record Live(Vec3 centre, ShockShell shell, long start) {}

    private ShockShellRenderer() {}

    public static void add(Vec3 centre, ShockShell shell) {
        bind(Minecraft.getInstance().level);
        if (scene == null) return;
        if (SHELLS.size() >= MAX_SHELLS) SHELLS.removeFirst();
        SHELLS.addLast(new Live(centre, shell, scene.getGameTime()));
    }

    private static void bind(ClientLevel level) {
        if (scene != level) {
            SHELLS.clear();
            scene = level;
        }
    }

    public static int activeCount() { return SHELLS.size(); }
    public static void clear() { SHELLS.clear(); }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft minecraft = Minecraft.getInstance();
        bind(minecraft.level);
        if (scene == null) return;
        long now = scene.getGameTime();
        SHELLS.removeIf(live -> now < live.start() || now - live.start() >= live.shell().duration());
        if (SHELLS.isEmpty()) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        Matrix4f matrix = pose.last().pose();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(SHELL);
        for (Live live : SHELLS) {
            if (live.centre().distanceToSqr(camera) > 112 * 112) continue;
            ShockShell shell = live.shell();
            float t = Mth.clamp((now - live.start() + partial) / shell.duration(), 0, 1);
            int argb = shell.argb(t);
            if ((argb >>> 24) == 0) continue;
            float radius = shell.radius(t);
            float half = shell.thickness() * .5f;
            sphere(consumer, matrix, live.centre(), radius + half, argb);
            float inner = Math.max(0, radius - half);
            if (inner > .025f) sphere(consumer, matrix, live.centre(), inner, withAlpha(argb, (argb >>> 24) * .32f));
        }
        pose.popPose();
        buffers.endBatch(SHELL);
    }

    private static int withAlpha(int argb, float alpha) {
        return (Mth.clamp(Math.round(alpha), 0, 255) << 24) | (argb & 0xFFFFFF);
    }

    private static void sphere(VertexConsumer out, Matrix4f matrix, Vec3 centre, float radius, int argb) {
        for (int latitude = 0; latitude < LATITUDE_SEGMENTS; latitude++) {
            double lower = -Math.PI / 2 + Math.PI * latitude / LATITUDE_SEGMENTS;
            double upper = -Math.PI / 2 + Math.PI * (latitude + 1) / LATITUDE_SEGMENTS;
            for (int longitude = 0; longitude < LONGITUDE_SEGMENTS; longitude++) {
                double first = Math.PI * 2 * longitude / LONGITUDE_SEGMENTS;
                double second = Math.PI * 2 * (longitude + 1) / LONGITUDE_SEGMENTS;
                Vec3 a = point(centre, radius, lower, first);
                Vec3 b = point(centre, radius, lower, second);
                Vec3 c = point(centre, radius, upper, second);
                Vec3 d = point(centre, radius, upper, first);
                vertex(out, matrix, a, argb);
                vertex(out, matrix, b, argb);
                vertex(out, matrix, c, argb);
                vertex(out, matrix, d, argb);
            }
        }
    }

    private static Vec3 point(Vec3 centre, double radius, double latitude, double longitude) {
        double horizontal = Math.cos(latitude) * radius;
        return centre.add(Math.cos(longitude) * horizontal, Math.sin(latitude) * radius, Math.sin(longitude) * horizontal);
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 point, int argb) {
        out.addVertex(matrix, (float)point.x, (float)point.y, (float)point.z).setColor(argb);
    }
}
