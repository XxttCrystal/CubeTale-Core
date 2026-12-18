package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.client.effect.RuneScriptRenderer;
import com.xxttcrystal.cube_tale_magic_lib.item.ManaBraceletItem;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;
import top.theillusivec4.curios.api.client.ICurioRenderer;

/**
 * Worn mana bracelet: no band, only three rings of enchanting script ({@code minecraft:alt}, the enchanting table's
 * font) drawn with the font renderer around the right wrist. Letters re-roll at random, colours run through the
 * spell_gui violet-blue-cyan palette with a different depth per ring, each ring spins at its own uneven speed and its
 * tilt sways (design/learning/render_bracelet.py holds the reference numbers). Third person and other players: Curios
 * renderer on the right arm. First person: {@link RenderArmEvent} for the empty right hand.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class BraceletRenderer implements ICurioRenderer {
    /** Model pixels per font pixel: a 7 px glyph is about one model pixel tall. */
    private static final float FONT_PX = 0.14f;
    // radius, height above the hand end, tilt slope, base speed (rad/s), wobble amplitude, wobble rate (all model px)
    private static final float[][] RINGS = {
            {3.7f, 2.6f, 0.30f, 1.1f, 0.9f, 0.7f},
            {4.2f, 2.9f, -0.26f, -0.75f, 0.55f, 1.1f},
            {4.7f, 2.4f, 0.14f, 0.5f, 0.22f, 1.7f}};
    /** Per ring: brightness and mix towards white (inner deep, outer pale). */
    private static final float[][] DEPTH = {{0.70f, 0.0f}, {0.95f, 0.10f}, {1.15f, 0.35f}};
    private static final float[][] PALETTE = {{143, 92, 255}, {77, 148, 255}, {128, 224, 255}};
    private static final int GLOW = 0x7A60D6;

    @EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Registration {
        @SubscribeEvent
        static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> CuriosRendererRegistry.register(ModItems.MANA_BRACELET.get(), BraceletRenderer::new));
        }
    }

    @Override
    public <T extends LivingEntity, M extends net.minecraft.client.model.EntityModel<T>> void render(
            ItemStack stack, SlotContext slotContext, PoseStack pose, RenderLayerParent<T, M> parent,
            MultiBufferSource buffers, int light, float limbSwing, float limbSwingAmount, float partialTicks,
            float ageInTicks, float netHeadYaw, float headPitch) {
        if (!(parent.getModel() instanceof HumanoidModel<?> model)) return;
        LivingEntity entity = slotContext.entity();
        pose.pushPose();
        model.rightArm.translateAndRotate(pose);
        renderRings(pose, buffers, entity.getId(), entity.tickCount + partialTicks, slim(entity));
        pose.popPose();
    }

    /** First person: the event's pose is the hand renderer's, before the arm part applies its own offset. */
    @SubscribeEvent
    public static void firstPerson(RenderArmEvent event) {
        if (event.getArm() != HumanoidArm.RIGHT) return;
        AbstractClientPlayer player = event.getPlayer();
        if (!ManaBraceletItem.wearing(player)) return;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        // Vanilla first-person right arm part: pivot (-5, 2, 0), no rotation (renderHand sets xRot 0).
        pose.translate(-5 / 16f, 2 / 16f, 0);
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        renderRings(pose, event.getMultiBufferSource(), player.getId(), player.tickCount + partial, slim(player));
        pose.popPose();
    }

    private static boolean slim(LivingEntity entity) {
        return entity instanceof AbstractClientPlayer p && p.getSkin().model() == net.minecraft.client.resources.PlayerSkin.Model.SLIM;
    }

    /** Pose: right arm part space (pivot at the shoulder, y down, 1 unit = 1 block). */
    static void renderRings(PoseStack pose, MultiBufferSource buffers, int seed, float ticks, boolean slim) {
        Font font = Minecraft.getInstance().font;
        float seconds = ticks / 20f;
        // Arm cube: x -3..1 (wide) or -2..1 (slim), y -2..10, z -2..2; the hand end is y = 10.
        float centreX = slim ? -0.5f : -1f;
        for (int i = 0; i < RINGS.length; i++) {
            float[] ring = RINGS[i];
            float radius = ring[0];
            float lean = (float) Math.atan(ring[2] * (1 + 0.3 * Math.sin(0.9 * seconds + i * 1.7)));
            float direction = (float) (i * 2.1 + 0.35 * Math.sin(0.5 * seconds + i) + 0.15 * seconds * (i % 2 == 1 ? 1 : -1));
            float spin = (float) (ring[3] * seconds + ring[4] * Math.sin(ring[5] * seconds + i * 2.1));
            pose.pushPose();
            pose.translate(centreX / 16f, (10 - ring[1]) / 16f, 0);
            pose.mulPose(Axis.YP.rotation(direction));
            pose.mulPose(Axis.XP.rotation(lean));
            pose.mulPose(Axis.YP.rotation(-direction + spin));
            drawRing(pose, buffers, font, seed * 31 + i, ticks, radius, i, seconds);
            pose.popPose();
        }
    }

    private static void drawRing(PoseStack pose, MultiBufferSource buffers, Font font, int seed, float ticks,
                                 float radius, int ring, float seconds) {
        float circumference = Mth.TWO_PI * radius;
        float scale = FONT_PX / 16f;
        float cursor = 0;
        for (int n = 0; cursor < circumference / FONT_PX - 4; n++) {
            Component glyph = RuneScriptRenderer.glyph(seed, n, ticks);
            int width = font.width(glyph) + 1;
            float angle = (cursor + width / 2f) * FONT_PX / radius;
            int argb = 0xFF000000 | colour(ring, n, seconds);
            pose.pushPose();
            pose.mulPose(Axis.YP.rotation(-angle));
            pose.translate(0, 0, radius / 16f);
            pose.scale(scale, scale, scale);
            RuneScriptRenderer.drawGlyph(pose, buffers, font, glyph, width, argb, 0x55000000 | GLOW,
                    0xB0000000 | (colour(ring, n, seconds) & 0xFFFFFF));
            pose.popPose();
            cursor += width;
        }
    }

    /** spell_gui palette position flows with time and glyph index; the ring's depth sets the lightness. */
    private static int colour(int ring, int n, float seconds) {
        float t = (float) (0.5 + 0.5 * Math.sin(seconds * 1.4 + n * 0.32 + ring * 2.0));
        int k = Math.min(1, (int) (t * 2));
        float f = t * 2 - k;
        float wave = (float) Math.sin(seconds * 0.9 + n * 0.71 + ring);
        float brightness = DEPTH[ring][0] * (1 + 0.12f * wave), whiten = Math.max(0, DEPTH[ring][1] + 0.08f * wave);
        int rgb = 0;
        for (int c = 0; c < 3; c++) {
            float v = PALETTE[k][c] + (PALETTE[k + 1][c] - PALETTE[k][c]) * f;
            v = (v + (255 - v) * whiten) * brightness;
            rgb = rgb << 8 | Mth.clamp(Math.round(v), 0, 255);
        }
        return rgb;
    }

    /** Whether the local player shows the rings in first person (for tests). */
    public static boolean showsFirstPerson(Player player) { return ManaBraceletItem.wearing(player); }
}
