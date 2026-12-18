package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.combat.CombatRollProtection;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/** Full-bright flowing gold follows the actual vanilla skin and its visible outer parts. */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class RollAuraLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final int FULL_BRIGHT = 0xF000F0;
    private static final Map<ResourceLocation, RenderType> BODY_TYPES = new HashMap<>();
    private static final Map<ResourceLocation, RenderType> SHELL_TYPES = new HashMap<>();
    private static ShaderInstance shader;

    private RollAuraLayer(PlayerRenderer renderer) { super(renderer); }

    @SubscribeEvent
    public static void registerShader(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "roll_aura"),
                DefaultVertexFormat.NEW_ENTITY), loaded -> {
                    shader = loaded;
                    BODY_TYPES.clear();
                    SHELL_TYPES.clear();
                });
    }

    @SubscribeEvent
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (var skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) renderer.addLayer(new RollAuraLayer(renderer));
        }
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float limbSwing, float limbAmount, float partialTick, float age, float yaw, float pitch) {
        int color = phaseColor(player, partialTick, 0xFF);
        if (color == 0) return;
        ResourceLocation skin = player.getSkin().texture();
        var body = buffers.getBuffer(type(BODY_TYPES, skin, false));
        getParentModel().renderToBuffer(pose, body, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color);
        var shell = buffers.getBuffer(type(SHELL_TYPES, skin, true));
        getParentModel().renderToBuffer(pose, shell, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, shellColor(color));
    }

    public static void renderArm(PoseStack pose, MultiBufferSource buffers, AbstractClientPlayer player,
                                 ModelPart arm, ModelPart sleeve) {
        int color = phaseColor(player, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true), 0xC8);
        if (color == 0) return;
        ResourceLocation skin = player.getSkin().texture();
        var body = buffers.getBuffer(type(BODY_TYPES, skin, false));
        arm.render(pose, body, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color);
        sleeve.render(pose, body, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color);
        var shell = buffers.getBuffer(type(SHELL_TYPES, skin, true));
        arm.render(pose, shell, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, shellColor(color));
        sleeve.render(pose, shell, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, shellColor(color));
    }

    private static int phaseColor(AbstractClientPlayer player, float partialTick, int intensity) {
        if (shader == null || player.isInvisible() || player.isSpectator() || !player.isAlive()) return 0;
        long ticks = CombatRollProtection.remaining(player);
        float remaining;
        if (ticks > 0) remaining = (ticks - partialTick) / CombatRollProtection.PROTECTION_TICKS;
        else if (com.xxttcrystal.cube_tale_magic_lib.effect.Invulnerability.golden(player))
            remaining = .5f + .48f * Mth.cos(((player.tickCount % 32) + partialTick) * (Mth.TWO_PI / 32));
        else return 0;
        int encodedPhase = Math.clamp(Mth.ceil(remaining * 255), 1, 255);
        return (encodedPhase << 24) | ((intensity & 0xFF) << 16) | 0x00FF;
    }

    private static int shellColor(int color) { return color | 0x00FF00; }

    private static RenderType type(Map<ResourceLocation, RenderType> cache, ResourceLocation texture, boolean additive) {
        if (cache.size() >= 256 && !cache.containsKey(texture)) cache.clear();
        return cache.computeIfAbsent(texture, key -> RenderType.create(
                CubeTaleMagicLib.MOD_ID + (additive ? "_roll_aura_shell" : "_roll_aura"),
                DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 8192, false, !additive,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(() -> shader))
                        .setTextureState(new RenderStateShard.TextureStateShard(key, false, false))
                        .setTransparencyState(additive ? RenderStateShard.LIGHTNING_TRANSPARENCY : RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false)));
    }
}
