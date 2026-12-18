package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.effect.ColdEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ColdLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation ICE = ResourceLocation.withDefaultNamespace("textures/block/blue_ice.png");
    private ColdLayer(PlayerRenderer renderer) { super(renderer); }

    @SubscribeEvent public static void layers(EntityRenderersEvent.AddLayers event) {
        FrozenPose.clear();
        for (var skin : event.getSkins())
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) renderer.addLayer(new ColdLayer(renderer));
        var installed = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<LivingEntityRenderer<?,?>, Boolean>());
        for (var type : event.getEntityTypes()) {
            if (event.getRenderer(type) instanceof LivingEntityRenderer<?,?> renderer
                    && !(renderer instanceof PlayerRenderer) && installed.add(renderer)) addFrozenLayer(renderer);
        }
    }

    /** A translucent coat follows the actual animated mob, including quadrupeds and flying enemies.
     * The visible modifier already reaches tracking clients, so an area freeze sends no extra per-mob FX. */
    private static <T extends LivingEntity, M extends EntityModel<T>> void addFrozenLayer(LivingEntityRenderer<T,M> renderer) {
        renderer.addLayer(new RenderLayer<T,M>(renderer) {
            @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, T actor,
                                         float swing, float amount, float partial, float age, float yaw, float pitch) {
                if (actor instanceof Player || actor.isInvisible() || !actor.isAlive()
                        || !ColdEffects.visible(actor, ColdEffects.FROZEN.getId())) return;
                FrozenPose.coat(pose, buffers, light, () ->
                        getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(ICE)),
                                light, OverlayTexture.NO_OVERLAY, 0xA1C2EBFF));
            }
        });
    }

    private static int state(AbstractClientPlayer p) {
        if (p.isInvisible() || p.isSpectator()) return 0;
        if (ColdEffects.visible(p, ColdEffects.FROZEN.getId())) return 2;
        return ColdEffects.visible(p, ColdEffects.CHILL.getId()) ? 1 : 0;
    }

    @Override public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
            float swing, float amount, float partial, float age, float yaw, float pitch) {
        int state = state(player);
        if (state == 0) return;
        var model = getParentModel();
        var skin = buffers.getBuffer(RenderType.entityTranslucent(player.getSkin().texture()));
        model.renderToBuffer(pose, skin, light, OverlayTexture.NO_OVERLAY, state == 1 ? 0xA880DCFF : 0xCD548CFE);
        if (state == 1) {
            model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(ICE)), 0xF000F0,
                    OverlayTexture.NO_OVERLAY, 0x57C5F3FF);
            return;
        }
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(ICE)), light,
                OverlayTexture.NO_OVERLAY, 0xA8CAEEFF);
        // Leave the eyes clear. Offset the brow, shoulders, cuffs and boots on opposite sides.
        shard(pose, buffers, light, model.head, -.19f, -.44f, .07f, .22f, -17);
        shard(pose, buffers, light, model.head, .22f, -.32f, -.14f, .15f, 23);
        shard(pose, buffers, light, model.body, -.16f, .35f, -.13f, .24f, -27);
        shard(pose, buffers, light, model.body, .12f, .56f, -.14f, .18f, 15);
        shard(pose, buffers, light, model.body, .08f, .22f, .15f, .31f, 21);
        shard(pose, buffers, light, model.body, -.16f, .59f, .13f, .21f, -16);
        for (int side : new int[]{-1, 1}) {
            var arm = side > 0 ? model.leftArm : model.rightArm;
            var leg = side > 0 ? model.leftLeg : model.rightLeg;
            shard(pose, buffers, light, arm, side*.12f, .02f, .03f, .29f, side*18);
            shard(pose, buffers, light, arm, side*.12f, .34f, -.09f, .17f, -side*28);
            shard(pose, buffers, light, arm, side*.04f, .52f, .08f, .22f, side*12);
            shard(pose, buffers, light, leg, side*.08f, .21f, -.1f, .19f, -side*22);
            shard(pose, buffers, light, leg, side*.07f, .53f, .035f, .29f, side*14);
        }
    }

    private static void shard(PoseStack pose, MultiBufferSource buffers, int light, ModelPart part,
                              float x, float y, float z, float size, float tilt) {
        pose.pushPose();
        part.translateAndRotate(pose);
        shard(pose, buffers, light, x, y, z, size, tilt);
        pose.popPose();
    }

    static void shard(PoseStack pose, MultiBufferSource buffers, int light,
                      float x, float y, float z, float size, float tilt) {
        pose.translate(x,y,z);
        pose.mulPose(Axis.ZP.rotationDegrees(tilt));
        pose.mulPose(Axis.YP.rotationDegrees(23));
        pose.scale(size, size * 1.3f, size);
        pose.translate(-.5, -.5, -.5);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(Blocks.PACKED_ICE.defaultBlockState(),
                pose, buffers, light, OverlayTexture.NO_OVERLAY);
    }

    public static void arm(PoseStack pose, MultiBufferSource buffers, AbstractClientPlayer p, ModelPart arm, ModelPart sleeve, int light) {
        int state = state(p);
        if (state == 0) return;
        var layer = buffers.getBuffer(RenderType.entityTranslucent(state == 2 ? ICE : p.getSkin().texture()));
        int color = state == 2 ? 0xBECAEEFF : 0xA880DCFF;
        arm.render(pose, layer, light, OverlayTexture.NO_OVERLAY, color);
        sleeve.render(pose, layer, light, OverlayTexture.NO_OVERLAY, color);
        if (state == 1) {
            var frost = buffers.getBuffer(RenderType.entityTranslucent(ICE));
            arm.render(pose, frost, 0xF000F0, OverlayTexture.NO_OVERLAY, 0x57C5F3FF);
            sleeve.render(pose, frost, 0xF000F0, OverlayTexture.NO_OVERLAY, 0x57C5F3FF);
        }
    }

    @EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
    public static final class Snow {
        @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
            var mc = Minecraft.getInstance();
            FrozenPose.tick(mc);
            if (mc.level == null || mc.player == null || mc.isPaused()) return;
            for (var p : mc.level.players()) {
                if (p.distanceToSqr(mc.player) > 48*48) continue;
                int state = state(p);
                if (state == 0) continue;
                var random = p.getRandom();
                var eye = mc.gameRenderer.getMainCamera().getPosition();
                boolean first = p == mc.player && mc.options.getCameraType().isFirstPerson();
                int count = first ? 1 : state == 1 ? 2 : 1;
                for (int i = 0; i < count; i++) {
                    double a = random.nextDouble() * Math.PI * 2;
                    double r = .52 + random.nextDouble() * .5;
                    double dx = Math.cos(a)*r, dz = Math.sin(a)*r;
                    double vx = eye.x-p.getX(), vz = eye.z-p.getZ();
                    if (!first && dx*vx+dz*vz > 0 && Math.abs(dx*vz-dz*vx)<.42*Math.hypot(vx,vz)) continue;
                    mc.level.addParticle(state == 2 && (p.tickCount & 1) == 1 ? ParticleTypes.ITEM_SNOWBALL : ParticleTypes.SNOWFLAKE,
                            p.getX()+dx, p.getY(.4+random.nextDouble()*.85), p.getZ()+dz, 0, -.04, 0);
                }
            }
        }
    }
}
