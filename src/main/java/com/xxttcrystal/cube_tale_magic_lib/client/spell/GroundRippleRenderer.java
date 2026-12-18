package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.CameraShake;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.Shockwave;
import com.xxttcrystal.cube_tale_magic_lib.client.effect.CameraShakeRenderer;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.GroundRipple;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class GroundRippleRenderer {
    private static final CameraShake SHAKE = new CameraShake(5.5, 0.7f, 1.2f, 0.55f,
            List.of(new CameraShake.Key(0, 1), new CameraShake.Key(2, 0.75f), new CameraShake.Key(6, 0)));
    private static final Direction[] FACES = Direction.values();
    private record Pulse(long start, float strength, int seed) {}
    private static final List<Pulse> pulses = new ArrayList<>();
    private GroundRippleRenderer() {}
    static void clear() { pulses.clear(); }
    public static void tremor(float strength, int seed) {
        var level = Minecraft.getInstance().level;
        if (level == null || !(strength > 0 && strength <= 1)) return;
        long now = level.getGameTime();
        pulses.removeIf(pulse -> now - pulse.start >= 6 || pulse.start == now && pulse.strength <= strength);
        if (pulses.stream().noneMatch(pulse -> pulse.start == now)) pulses.add(new Pulse(now, strength, seed));
    }
    public static CameraShake.Offset shakeOffset(double now, double screenScale) {
        CameraShake.Offset best = CameraShake.Offset.ZERO;
        double strongest = 0;
        for (var pulse : pulses) {
            var offset = SHAKE.sample(now - pulse.start, pulse.seed, screenScale * pulse.strength);
            double magnitude = offset.yaw()*offset.yaw() + offset.pitch()*offset.pitch() + offset.roll()*offset.roll();
            if (magnitude > strongest) { strongest = magnitude; best = offset; }
        }
        return best;
    }
    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.player.isSpectator() || pulses.isEmpty()) return;
        var offset = shakeOffset(mc.level.getGameTime() + event.getPartialTick(), mc.options.screenEffectScale().get());
        CameraShakeRenderer.apply(event, offset);
    }

    private static int hash(BlockPos block, int seed) {
        long bits = block.asLong() ^ seed;
        bits = (bits ^ bits >>> 33) * 0xff51afd7ed558ccdL;
        return (int)(bits ^ bits >>> 33);
    }
    static void dust(ClientLevel level, GroundRipple ground, int seed, int age) {
        var random = RandomSource.create(seed * 31L + age);
        double radius = ground.radius() * (age % ground.interval()) / ground.interval();
        for (int index = 0; index < 8; index++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double worldX = ground.center().x + Math.cos(angle) * radius, worldZ = ground.center().z + Math.sin(angle) * radius;
            for (var cell : ground.columnAt(worldX, worldZ)) {
                if (!level.hasChunkAt(cell.block())) continue;
                var state = level.getBlockState(cell.block());
                if (state.isAir()) continue;
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), worldX, cell.top() + 0.13, worldZ,
                        Math.cos(angle) * 0.055, 0.06 + random.nextDouble() * 0.08, Math.sin(angle) * 0.055);
            }
        }
    }

    static void draw(PoseStack pose, Vec3 camera, ClientLevel level, GroundRipple ground, int seed, float age) {
        var mc = Minecraft.getInstance();
        var buffers = mc.renderBuffers().bufferSource();
        var used = new HashSet<RenderType>();
        var random = RandomSource.create(seed);
        var center = ground.center();
        float phase = age % ground.interval() / ground.interval();
        double radius = ground.radius() * Shockwave.Easing.LINEAR.apply(phase);
        var overlayType = RenderType.debugQuads();
        pose.pushPose(); pose.translate(-camera.x, -camera.y, -camera.z);
        for (var cell : ground.cells()) {
            var pos = cell.block();
            int bits = hash(pos, seed);
            boolean fissure = Math.floorMod(bits, 123) == 0;
            double dx = pos.getX() + 0.5 - center.x, dz = pos.getZ() + 0.5 - center.z;
            double distance = Math.hypot(dx, dz);
            double travel = (distance / ground.radius() * 0.78 + (bits >>> 8 & 15) * 0.002) * ground.interval();
            double since = age - travel;
            double progress = since < 0 ? 1 : since % ground.interval() / (ground.interval() * 0.38);
            double crest = progress >= 1 ? 0 : Math.sin(Math.PI * progress);
            boolean lift = crest > 0 && (bits & 3) != 0;
            if ((!fissure && !lift) || !level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            if (state.getRenderShape() != RenderShape.MODEL) continue;
            pose.pushPose(); pose.translate(pos.getX(), pos.getY(), pos.getZ());
            if (lift) {
                double height = crest * crest * (0.13 + 0.31 * (1 - Math.min(1, distance / ground.radius()))) * (0.75 + (bits >>> 12 & 15) / 32.0);
                pose.translate(0.5, 1 + height, 0.5);
                pose.mulPose(Axis.XP.rotationDegrees((float)(height * (dz / Math.max(1, distance) * 21 + (bits & 7) - 3))));
                pose.mulPose(Axis.ZP.rotationDegrees((float)(height * (-dx / Math.max(1, distance) * 21 + (bits >>> 3 & 7) - 3))));
                pose.translate(-0.5, -1, -0.5);
                var renderer = mc.getBlockRenderer();
                var model = renderer.getBlockModel(state);
                var data = model.getModelData(level, pos, state, ModelData.EMPTY);
                random.setSeed(state.getSeed(pos));
                for (var type : model.getRenderTypes(state, random, data)) {
                    var drawType = type == RenderType.translucent() ? RenderType.translucentMovingBlock() : type;
                    var consumer = buffers.getBuffer(drawType);
                    int light = LevelRenderer.getLightColor(level, pos.above());
                    for (int face = 0; face <= FACES.length; face++) {
                        Direction direction = face == FACES.length ? null : FACES[face];
                        random.setSeed(state.getSeed(pos));
                        for (var quad : model.getQuads(state,direction,random,data,type)) {
                            int tint = quad.isTinted() ? mc.getBlockColors().getColor(state,level,pos,quad.getTintIndex()) : -1;
                            float shade = level.getShade(quad.getDirection(),quad.isShade());
                            consumer.putBulkData(pose.last(),quad,(tint >> 16 & 255)/255f*shade,(tint >> 8 & 255)/255f*shade,
                                    (tint & 255)/255f*shade,1,light,OverlayTexture.NO_OVERLAY);
                        }
                    }
                    used.add(drawType);
                }
            }
            if (fissure) {
                double top = cell.top() - pos.getY() + 0.009;
                var out = buffers.getBuffer(overlayType);
                strip(out, pose, 0.08, 0.24, 0.42, 0.48, top, 0.028, 0xd7241d18);
                strip(out, pose, 0.42, 0.48, 0.58, 0.44, top, 0.024, 0xd7241d18);
                strip(out, pose, 0.58, 0.44, 0.91, 0.77, top, 0.017, 0xd7241d18);
                strip(out, pose, 0.42, 0.48, 0.24, 0.73, top, 0.012, 0xcf30251e);
            }
            pose.popPose();
        }
        for (var type : used) buffers.endBatch(type);
        var ring = buffers.getBuffer(overlayType);
        for (int index = 0; index < 96 && radius > 0.1; index++) {
            double from = 2 * Math.PI * index / 96, to = 2 * Math.PI * (index + 1) / 96;
            double startX = center.x + Math.cos(from)*radius, endX = center.x + Math.cos(to)*radius;
            double startZ = center.z + Math.sin(from)*radius, endZ = center.z + Math.sin(to)*radius;
            for (var cell : ground.columnAt((startX+endX)/2, (startZ+endZ)/2)) {
                if (level.hasChunkAt(cell.block()) && !level.getBlockState(cell.block()).isAir())
                    strip(ring, pose, startX, startZ, endX, endZ, cell.top()+0.017, 0.065, 0x566e5b49);
            }
        }
        buffers.endBatch(overlayType); pose.popPose();
    }
    private static void strip(VertexConsumer out, PoseStack pose, double startX, double startZ, double endX, double endZ,
                              double height, double width, int color) {
        double length = Math.hypot(endX-startX, endZ-startZ);
        float offsetX = (float)((startZ-endZ)*width/length), offsetZ = (float)((endX-startX)*width/length);
        var matrix = pose.last().pose();
        out.addVertex(matrix,(float)startX+offsetX,(float)height,(float)startZ+offsetZ).setColor(color);
        out.addVertex(matrix,(float)endX+offsetX,(float)height,(float)endZ+offsetZ).setColor(color);
        out.addVertex(matrix,(float)endX-offsetX,(float)height,(float)endZ-offsetZ).setColor(color);
        out.addVertex(matrix,(float)startX-offsetX,(float)height,(float)startZ-offsetZ).setColor(color);
    }
}
