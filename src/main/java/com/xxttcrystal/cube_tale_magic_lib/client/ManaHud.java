package com.xxttcrystal.cube_tale_magic_lib.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;

/** Psi-style mana bar on the right edge: GLSL animated fill, hue-shifting value text, regen fragments. */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class ManaHud {
    private static final ResourceLocation FRAME = id("hud/mana/frame");
    private static final int FRAME_W = 12, FRAME_H = 82, FILL_W = 6, FILL_H = 76, MARGIN = 4, MAX_SHARDS = 48;
    private static final RandomSource RANDOM = RandomSource.create();
    private static final List<Shard> SHARDS = new ArrayList<>();
    private static ShaderInstance shader;
    private static double lastMana = -1;
    private static long lastNanos;

    private ManaHud() {}

    @SubscribeEvent
    public static void shaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), id("mana_bar"),
                DefaultVertexFormat.POSITION_TEX), loaded -> shader = loaded);
    }

    @SubscribeEvent
    public static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CHAT, id("mana_bar"), ManaHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || !(minecraft.getCameraEntity() instanceof Player player) || player.isSpectator()) return;
        double max = Mana.max(player);
        if (max <= 0) return;
        double current = Mana.get(player);
        float ratio = (float) Mth.clamp(current / max, 0, 1);
        float time = (System.nanoTime() % 3_600_000_000_000L) / 1.0e9f;
        var meter = drawMeter(graphics, 0, ratio, ratio, time, shader,
                (long)Math.floor(current), textColor(ratio,time));
        updateShards(current, max, meter.x()+3, meter.fillTop());
        drawShards(graphics, meter.y()+3+FILL_H);
    }

    public record Meter(int x, int y, int fillTop) {}

    /** Right-aligned resource columns share the sprite, pixel grid, fill uniforms and label baseline.
     * Coverage may temporarily exceed the current ratio while a client shader dissolves spent pixels. */
    public static Meter drawMeter(GuiGraphics graphics, int column, float ratio, float coverage, float time,
                                  ShaderInstance material, long value, int textColor) {
        int x = graphics.guiWidth() - FRAME_W - MARGIN - column*24;
        int y = (graphics.guiHeight() - FRAME_H) / 2;
        int height = Math.round(FILL_H * Mth.clamp(coverage,ratio,1));
        int bottom = y+3+FILL_H;
        graphics.blitSprite(FRAME, x, y, FRAME_W, FRAME_H);
        if (height>0 && material!=null) {
            graphics.flush();
            drawFill(graphics,x+3,bottom-height,height,ratio,time,material);
        }
        var font=Minecraft.getInstance().font;
        String text=Long.toString(value);
        graphics.drawString(font,text,x+FRAME_W/2-font.width(text)/2,y+FRAME_H+3,textColor,true);
        return new Meter(x,y,bottom-Math.round(FILL_H*ratio));
    }

    private static void drawFill(GuiGraphics graphics, int x, int y, int height, float ratio, float time, ShaderInstance shader) {
        float v0 = 1 - height / (float) FILL_H;
        shader.safeGetUniform("ManaTime").set(time);
        shader.safeGetUniform("ManaFill").set(ratio);
        RenderSystem.setShader(() -> shader);
        RenderSystem.enableBlend();
        Matrix4f pose = graphics.pose().last().pose();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.addVertex(pose, x, y, 0).setUv(0, v0);
        buffer.addVertex(pose, x, y + height, 0).setUv(0, 1);
        buffer.addVertex(pose, x + FILL_W, y + height, 0).setUv(1, 1);
        buffer.addVertex(pose, x + FILL_W, y, 0).setUv(1, v0);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.disableBlend();
    }

    /** Blue dominant with purple accents; the lower the mana the more purple. */
    private static int textColor(float ratio, float time) {
        float wave = Mth.sin(time * 2.5f) * 0.5f + 0.5f;
        float hue = Mth.lerp(ratio, 0.80f, 0.60f) + (wave - 0.5f) * 0.06f; // 0.60 blue .. 0.80 purple
        return 0xFF000000 | Mth.hsvToRgb(hue, 0.55f, 1.0f);
    }

    private static void updateShards(double current, double max, int left, int top) {
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0 : Math.min(0.1f, (now - lastNanos) / 1.0e9f);
        lastNanos = now;
        boolean regenerating = lastMana >= 0 && current > lastMana && current < max;
        lastMana = current;
        if (regenerating) {
            for (int i = 0; i < 3 && SHARDS.size() < MAX_SHARDS; i++) {
                SHARDS.add(new Shard(left + RANDOM.nextFloat() * (FILL_W - 1), top - 1 - RANDOM.nextFloat() * 2,
                        (RANDOM.nextFloat() - 0.5f) * 6, -6 - RANDOM.nextFloat() * 8, 0.6f + RANDOM.nextFloat() * 0.5f,
                        RANDOM.nextFloat()));
            }
        }
        SHARDS.removeIf(shard -> !shard.step(dt));
    }

    private static void drawShards(GuiGraphics graphics, int bottom) {
        for (Shard shard : SHARDS) {
            if (shard.y > bottom) continue;
            boolean blink = ((int) (shard.age * 14 + shard.seed * 7) & 1) == 0;
            float life = 1 - shard.age / shard.lifetime;
            int alpha = (int) (255 * life * (blink ? 1 : 0.35f));
            int rgb = Mth.hsvToRgb(Mth.lerp(shard.seed, 0.58f, 0.78f), 0.5f, 1.0f);
            int px = Math.round(shard.x), py = Math.round(shard.y);
            graphics.fill(px, py, px + 1, py + 1, (alpha << 24) | rgb);
        }
    }

    private static final class Shard {
        float x, y, vx, vy, age;
        final float lifetime, seed;

        Shard(float x, float y, float vx, float vy, float lifetime, float seed) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy; this.lifetime = lifetime; this.seed = seed;
        }

        boolean step(float dt) {
            age += dt;
            vy += 40 * dt; // GUI pixels per second², shards pop up then fall.
            x += vx * dt;
            y += vy * dt;
            return age < lifetime;
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path);
    }
}
