package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.GroundFracture;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

public final class GroundFractureRenderer {
    private static final RenderType TERRAIN = RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS);

    private static final RenderType LIGHT_SPIKES = RenderType.create("cube_tale_magic_lib_fracture_light",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 2048, false, false,
            RenderType.CompositeState.builder().setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY).setCullState(RenderStateShard.NO_CULL)
                    .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST).setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));

    private GroundFractureRenderer() {}

    public static void particles(ClientLevel level, GroundFracture path, int seed, int age) {
        if (age < 0 || age % 2 != 0) return;
        var random = RandomSource.create(seed * 31L + age);
        int count = age < 8 || age % 10 == 0 ? 7 : 2;
        for (int index = 0; index < count; index++) {
            var tiles = path.tiles();
            var tile = tiles.get(random.nextInt(tiles.size()));
            if (age < tile.row() * 0.18) continue;
            Vec3 pos = tile.center();
            var state = level.getBlockState(BlockPos.containing(pos.x, pos.y - 0.03, pos.z));
            if (state.isAir()) continue;
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.x, pos.y + 0.1, pos.z,
                    (random.nextDouble() - 0.5) * 0.16, 0.07 + random.nextDouble() * 0.17, (random.nextDouble() - 0.5) * 0.16);
            if (age % 10 == 0 && index == 0) level.addParticle(ParticleTypes.POOF, pos.x, pos.y + 0.16, pos.z, 0, 0.035, 0);
        }
    }

    public static void draw(PoseStack pose, Vec3 camera, ClientLevel level, GroundFracture path, int seed, float age, float remaining) {
        var minecraft = Minecraft.getInstance();
        var buffers = minecraft.renderBuffers().bufferSource();
        var out = buffers.getBuffer(TERRAIN);
        var materials = new java.util.HashMap<BlockPos, Material>();
        for (var tile : path.tiles()) {
            Vec3 pos = tile.center(), origin = pos.subtract(camera);
            BlockPos block = BlockPos.containing(pos.x, pos.y - 0.025, pos.z);
            var state = level.getBlockState(block);
            if (state.isAir()) continue;
            double open = Math.clamp((age - tile.row() * 0.18) / 3, 0, 1) * Math.clamp(remaining / 5, 0, 1);
            if (open < 0.005) continue;
            Material material = material(minecraft, level, materials, block);
            var patch = new Patch(out, pose.last(), material.sprite, material.light, origin, path.forward(), path.side(), material.tint);
            drawGround(patch, tile, path.halfLength(), path.halfWidth(), seed, open);
        }
        for (var tile : path.tiles()) {
            if (tile.lane() != 0) continue;
            double open = Math.clamp((age - tile.row() * 0.18) / 3, 0, 1) * Math.clamp(remaining / 5, 0, 1);
            if (open < 0.005) continue;
            for (int sign : new int[]{-1, 1}) {
                int branchSeed = seed + sign * 101;
                if (Math.floorMod(tile.row() + Math.floorMod(branchSeed, 5), 5) != 0
                        || noise(branchSeed + 59, tile.row()) < -0.25) continue;
                drawBranch(out, pose.last(), camera, minecraft, level, materials, path, tile, branchSeed, sign, open);
            }
        }
        buffers.endBatch(TERRAIN);
        int cycle = (int)(age / 10);
        if (cycle == 0) return;
        var glow = buffers.getBuffer(LIGHT_SPIKES);
        double phase = (age % 10) / 10, intensity = Math.sin(Math.PI * phase) * Math.clamp(remaining / 5, 0, 1);
        for (var tile : path.tiles()) {
            if (tile.lane() != 0 || Math.floorMod(seed + tile.row() + cycle * 3, 5) != 0) continue;
            Vec3 center = tile.center();
            if (level.getBlockState(BlockPos.containing(center.x, center.y - 0.025, center.z)).isAir()) continue;
            double lean = noise(seed, tile.row() + cycle) * 0.44;
            Vec3 root = center.subtract(camera).add(path.side().scale(seam(seed, tile.row(), path.halfWidth()) + lean * phase))
                    .add(0, 0.12 + Math.sin(Math.PI * phase) * 0.42, 0);
            Vec3 tip = root.add(path.side().scale(lean)).add(path.forward().scale(0.18 + 0.12 * noise(seed + 73, tile.row())))
                    .add(0, 0.36 + 1.06 * intensity, 0);
            Vec3 axis = tip.subtract(root);
            Vec3 wing = axis.cross(root.add(tip).scale(-0.5)).normalize();
            if (wing.lengthSqr() < 0.5) wing = path.side();
            glowBlade(glow, pose.last(), root, tip, wing.scale(0.16), 0xff770e, 100 * intensity, true);
            glowBlade(glow, pose.last(), root, tip, wing.scale(0.044), 0xffe88e, 245 * intensity, false);
        }
        buffers.endBatch(LIGHT_SPIKES);
    }

    private static void glowBlade(VertexConsumer out, PoseStack.Pose pose, Vec3 root, Vec3 tip, Vec3 wing,
                                  int rgb, double alpha, boolean feather) {
        Vec3 middle = root.lerp(tip, 0.24);
        for (int sign : new int[]{-1, 1}) {
            lightVertex(out, pose, root, rgb, alpha * 0.35);
            lightVertex(out, pose, middle.add(wing.scale(sign)), rgb, feather ? 0 : alpha * 0.8);
            lightVertex(out, pose, tip, rgb, alpha * 0.45);
            lightVertex(out, pose, middle, rgb, alpha);
        }
    }

    private static void lightVertex(VertexConsumer out, PoseStack.Pose pose, Vec3 point, int rgb, double alpha) {
        out.addVertex(pose.pose(), (float)point.x, (float)point.y, (float)point.z)
                .setColor(rgb | ((int)alpha << 24));
    }

    private static Material material(Minecraft minecraft, ClientLevel level, java.util.Map<BlockPos, Material> materials, BlockPos block) {
        return materials.computeIfAbsent(block, key -> {
            var state = level.getBlockState(key);
            var model = minecraft.getBlockRenderer().getBlockModel(state);
            var face = model.getQuads(state, net.minecraft.core.Direction.UP, RandomSource.create(state.getSeed(key)),
                    model.getModelData(level, key, state, net.neoforged.neoforge.client.model.data.ModelData.EMPTY), null);
            var sprite = face.isEmpty() ? minecraft.getBlockRenderer().getBlockModelShaper().getTexture(state, level, key) : face.getFirst().getSprite();
            int tint = !face.isEmpty() && face.getFirst().isTinted() ? minecraft.getBlockColors().getColor(state, level, key, face.getFirst().getTintIndex()) : -1;
            return new Material(sprite, LevelRenderer.getLightColor(level, key.above()), tint);
        });
    }

    private static void drawBranch(VertexConsumer out, PoseStack.Pose pose, Vec3 camera, Minecraft minecraft, ClientLevel level,
                                   java.util.Map<BlockPos, Material> materials, GroundFracture path, GroundFracture.Tile tile,
                                   int seed, int sign, double open) {
        int row = tile.row();
        double width = path.halfWidth();
        double center = (seam(seed - sign * 101, row, width) + seam(seed - sign * 101, row + 1, width)) * 0.5 * open;
        double start = center + sign * width * 0.35 * open;
        double length = (1.15 + 0.45 * (noise(seed + 29, row) + 1)) * open;
        double drift = 0.28 * noise(seed + 43, row);
        int segments = 7;
        double previousAlong = 0;
        double previousAcross = start;
        for (int step = 1; step <= segments; step++) {
            double progress = step / (double)segments;
            double across = start + sign * length * progress;
            double along = length * progress * drift + 0.12 * noise(seed + row * 31, step) * Math.sin(Math.PI * progress);
            Vec3 sample = tile.center().add(path.forward().scale((along + previousAlong) * 0.5))
                    .add(path.side().scale((across + previousAcross) * 0.5));
            BlockPos block = BlockPos.containing(sample.x, sample.y - 0.025, sample.z);
            if (!level.hasChunkAt(block)) break;
            var state = level.getBlockState(block);
            var shape = state.getCollisionShape(level, block);
            if (state.isAir() || shape.isEmpty() || Math.abs(block.getY() + shape.max(net.minecraft.core.Direction.Axis.Y) - sample.y) > 0.08) break;
            Material material = material(minecraft, level, materials, block);
            var patch = new Patch(out, pose, material.sprite, material.light, tile.center().subtract(camera),
                    path.forward(), path.side(), material.tint);
            double alongDelta = along - previousAlong, acrossDelta = across - previousAcross;
            double distance = Math.hypot(alongDelta, acrossDelta);
            if (distance < 1e-6) continue;
            double radius = (0.025 * (1 - progress) + 0.006) * open;
            double alongOffset = -acrossDelta / distance * radius, acrossOffset = alongDelta / distance * radius;
            double startHeight = Math.abs(previousAcross) < width * 3 ? 0.12 : 0.025;
            double endHeight = Math.abs(across) < width * 3 ? 0.12 : 0.025;
            patch.vertex(previousAlong - alongOffset, previousAcross - acrossOffset, startHeight, 0, 0, 0.17);
            patch.vertex(along - alongOffset, across - acrossOffset, endHeight, 0, 0.5f, 0.17);
            patch.vertex(along + alongOffset, across + acrossOffset, endHeight, 0.5f, 0.5f, 0.17);
            patch.vertex(previousAlong + alongOffset, previousAcross + acrossOffset, startHeight, 0.5f, 0, 0.17);
            previousAlong = along;
            previousAcross = across;
        }
    }

    private static void drawGround(Patch patch, GroundFracture.Tile tile, double front, double width, int seed, double open) {
        int row = tile.row();
        double lane = tile.lane() * width * 2;
        patch.band(front, -width, width, -width, width, 0.018, 0.018, 0.018, 0.018, 0.15);
        double nearCenter = seam(seed, row, width) * open, farCenter = seam(seed, row + 1, width) * open;
        for (int sign : new int[]{-1, 1}) {
            int bankSeed = seed + sign * 101;
            Edge near = edge(bankSeed, row, sign, width, nearCenter, open);
            Edge far = edge(bankSeed, row + 1, sign, width, farCenter, open);
            double lip = width * 0.42 * open;
            patch.strip(front, near.inner - sign * lip, near.inner, far.inner - sign * lip, far.inner,
                    0.022, near.rim, 0.022, far.rim, lane, width, 0.35);
            patch.strip(front, near.inner, sign * 3 * width, far.inner, sign * 3 * width,
                    near.rim, near.outer, far.rim, far.outer, lane, width, 0.97);
            if (noise(bankSeed + 83, row) > 0.0) {
                double edge = (near.inner + far.inner) * 0.5;
                double size = width * (0.45 + 0.35 * (noise(bankSeed + 97, row) + 1)) * open;
                patch.strip(front * 0.55, edge - sign * size, edge - sign * size * 0.15,
                        edge - sign * size * 0.75, edge + sign * size * 0.08,
                        0.032, 0.045, 0.04, 0.055, lane, width, 0.48);
            }
        }
    }

    private record Edge(double inner, double rim, double outer) {}

    private static Edge edge(int seed, int row, int sign, double width, double center, double open) {
        double inner = center + sign * width * (0.56 + 0.28 * noise(seed, row)) * open;
        double rim = 0.025 + (0.065 + 0.04 * noise(seed + 17, row)) * open;
        return new Edge(inner, rim, 0.021);
    }

    private static double seam(int seed, int row, double width) {
        double phase = Math.floorMod(seed, 157) * 0.11;
        return width * (0.55 * Math.sin(phase + row * 0.64) + 0.25 * Math.sin(phase * 0.7 + row * 0.21)
                + 0.48 * noise(seed, row));
    }

    private static double noise(int seed, int row) {
        int bits = seed ^ row * 0x9e3779b9;
        bits = (bits ^ bits >>> 16) * 0x85ebca6b;
        bits = (bits ^ bits >>> 13) * 0xc2b2ae35;
        return Integer.toUnsignedLong(bits ^ bits >>> 16) / 2147483647.5 - 1;
    }

    private record Material(TextureAtlasSprite sprite, int light, int tint) {}

    private record Patch(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite, int light,
                         Vec3 base, Vec3 forward, Vec3 side, int tint) {
        void band(double half, double nearIn, double nearOut, double farIn, double farOut,
                  double nearLow, double nearHigh, double farLow, double farHigh, double shade) {
            vertex(-half, nearIn, nearLow, 0, 0, shade); vertex(half, farIn, farLow, 0, 0.5f, shade);
            vertex(half, farOut, farHigh, 0.5f, 0.5f, shade); vertex(-half, nearOut, nearHigh, 0.5f, 0, shade);
        }
        void strip(double half, double nearIn, double nearOut, double farIn, double farOut,
                   double nearLow, double nearHigh, double farLow, double farHigh, double lane, double width, double shade) {
            double startIn = Math.clamp(nearIn - lane, -width, width), startOut = Math.clamp(nearOut - lane, -width, width);
            double endIn = Math.clamp(farIn - lane, -width, width), endOut = Math.clamp(farOut - lane, -width, width);
            if (startIn == startOut && endIn == endOut) return;
            band(half, startIn, startOut, endIn, endOut,
                    height(startIn + lane, nearIn, nearOut, nearLow, nearHigh), height(startOut + lane, nearIn, nearOut, nearLow, nearHigh),
                    height(endIn + lane, farIn, farOut, farLow, farHigh), height(endOut + lane, farIn, farOut, farLow, farHigh), shade);
        }
        private static double height(double value, double from, double to, double low, double high) {
            return from == to ? low : low + Math.clamp((value - from) / (to - from), 0, 1) * (high - low);
        }
        void vertex(double along, double across, double up, float texU, float texV, double shade) {
            Vec3 point = base.add(forward.scale(along)).add(side.scale(across));
            out.addVertex(pose.pose(), (float)point.x, (float)(point.y + up), (float)point.z)
                    .setColor((int)((tint >> 16 & 255) * shade), (int)((tint >> 8 & 255) * shade), (int)((tint & 255) * shade), 255)
                    .setUv(sprite.getU(texU), sprite.getV(texV)).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
        }
    }
}
