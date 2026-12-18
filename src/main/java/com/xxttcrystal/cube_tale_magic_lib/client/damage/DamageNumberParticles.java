package com.xxttcrystal.cube_tale_magic_lib.client.damage;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.xxttcrystal.cube_tale_magic_lib.combat.display.DamageNumberDisplay;
import com.xxttcrystal.cube_tale_magic_lib.combat.display.DamageNumberPayload;
import com.xxttcrystal.cube_tale_magic_lib.combat.display.DamageNumberStyle;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Client-main-thread damage-number particles, with bounded active/pending work and depth-tested font drawing. */
public final class DamageNumberParticles {
    private static final ArrayDeque<DamageTextParticle> ACTIVE = new ArrayDeque<>();
    private static ClientLevel currentLevel;
    private static ByteBufferBuilder textBuffer;
    private static MultiBufferSource.BufferSource textBuffers;
    private static long received, accepted, rendered, occluded, invisible, offscreen;

    private DamageNumberParticles() {}

    /** Immutable inspection of the actual living particles; call on the client main thread. */
    public record Snapshot(String text, DamageNumberStyle style, int rgb, boolean infinity, UUID targetUuid,
            Vec3 position, int ageTicks, int lifetimeTicks, float opacity, float displayScale,
            float amount, Vec3 origin, Vec3 velocity) {}

    /** Cumulative client diagnostics, with no per-particle allocation until inspected. */
    public record Counters(long received, long accepted, long rendered, long occluded, long invisible, long offscreen) {}
    public static Counters debugCounters() {
        return new Counters(received, accepted, rendered, occluded, invisible, offscreen);
    }

    public static int activeCount() {
        maintain(Minecraft.getInstance());
        return ACTIVE.size();
    }

    public static List<Snapshot> snapshots() {
        maintain(Minecraft.getInstance());
        return ACTIVE.stream().map(DamageTextParticle::snapshot).toList();
    }

    /** Uses the original vanilla font's infinity glyph; small positive damage is never displayed as zero. */
    public static String formatAmount(float amount, boolean infinity) {
        if (infinity) return "\u221e";
        if (!Float.isFinite(amount) || amount <= 0) throw new IllegalArgumentException("Expected finite positive damage");
        BigDecimal rounded = new BigDecimal(Float.toString(amount)).setScale(1, RoundingMode.HALF_UP);
        return rounded.signum() == 0 ? "<0.1" : rounded.stripTrailingZeros().toPlainString();
    }

    static void receive(DamageNumberPayload payload) {
        received++;
        Minecraft minecraft = Minecraft.getInstance();
        maintain(minecraft);
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null || DamageNumberClientConfig.maximumActive() == 0
                || minecraft.options.particles().get() == ParticleStatus.MINIMAL
                || !level.dimension().location().equals(payload.dimension())) return;
        if (!(level.getEntity(payload.entityId()) instanceof LivingEntity mob) || !mob.getUUID().equals(payload.uuid())) return;
        Camera camera = minecraft.gameRenderer.getMainCamera();
        Frustum frustum = minecraft.levelRenderer.getFrustum();
        if (frustum == null || !visibleMob(minecraft, mob, camera, frustum)) return;
        if (payload.position().distanceToSqr(camera.getPosition()) > rangeSquared()) return;
        if (minecraft.options.particles().get() == ParticleStatus.DECREASED && level.random.nextBoolean()) return;
        double radius = Math.clamp(mob.getBbWidth() * 0.35, 0.15, 0.6);
        Vec3 offset = new Vec3((level.random.nextDouble() * 2 - 1) * radius,
                level.random.nextDouble() * 0.3, (level.random.nextDouble() * 2 - 1) * radius);
        Vec3 position = payload.position().add(offset);
        if (!clearSight(minecraft, camera.getPosition(), position)) { occluded++; return; }
        while (ACTIVE.size() >= DamageNumberClientConfig.maximumActive()) ACTIVE.removeFirst().remove();
        ACTIVE.addLast(new DamageTextParticle(level, payload, position));
        accepted++;
        // Enqueue at most the bounded live set each tick; evicted pending particles never reach ParticleEngine.
    }

    static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        maintain(minecraft);
        for (DamageTextParticle particle : ACTIVE) {
            if (!particle.submitted) {
                minecraft.particleEngine.add(particle);
                particle.submitted = true;
            }
        }
    }

    static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft minecraft = Minecraft.getInstance();
        maintain(minecraft);
        if (ACTIVE.isEmpty() || minecraft.player == null || minecraft.options.hideGui) return;
        Camera camera = event.getCamera();
        Frustum frustum = event.getFrustum();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (textBuffer == null) {
            textBuffer = new ByteBufferBuilder(65_536);
            textBuffers = MultiBufferSource.immediate(textBuffer);
        }
        // Numbers sharing a mob share the mob LOS check during this render, never a result from a previous frame.
        Map<Integer, Boolean> visibleTargets = new HashMap<>();
        PoseStack pose = event.getPoseStack();
        RenderSystem.enableDepthTest();
        for (DamageTextParticle particle : ACTIVE) {
            if (!(minecraft.level.getEntity(particle.targetId) instanceof LivingEntity mob)
                    || !mob.getUUID().equals(particle.targetUuid)) continue;
            boolean visible = visibleTargets.computeIfAbsent(particle.targetId,
                    ignored -> visibleMob(minecraft, mob, camera, frustum));
            if (!visible || !frustum.isVisible(particle.textBounds(partialTick))) continue;
            Vec3 position = particle.position(partialTick);
            if (position.distanceToSqr(camera.getPosition()) > rangeSquared()
                    || !clearSight(minecraft, camera.getPosition(), position)) continue;
            int alpha = Math.round(particle.opacity(partialTick) * 255);
            if (alpha < 4) continue; // Font's vanilla adjustColor treats alpha 0..3 as an opaque RGB color.
            Vec3 relative = position.subtract(camera.getPosition());
            pose.pushPose();
            pose.translate(relative.x, relative.y, relative.z);
            pose.mulPose(camera.rotation());
            float scale = particle.displayScale();
            pose.scale(scale, -scale, scale);
            int color = alpha << 24 | particle.style.rgb();
            int outline = alpha << 24 | outlineRgb(particle.style.rgb());
            minecraft.font.drawInBatch8xOutline(FormattedCharSequence.forward(particle.text, Style.EMPTY),
                    -minecraft.font.width(particle.text) / 2.0F, 0, color, outline,
                    pose.last().pose(), textBuffers, LightTexture.FULL_BRIGHT);
            rendered++;
            pose.popPose();
        }
        textBuffers.endBatch();
    }

    private static int outlineRgb(int rgb) {
        double luminance = (rgb >> 16 & 255) * 0.2126 + (rgb >> 8 & 255) * 0.7152 + (rgb & 255) * 0.0722;
        return luminance < 110 ? 0xEEEEEE : 0x202020;
    }

    private static boolean visibleMob(Minecraft minecraft, LivingEntity mob, Camera camera, Frustum frustum) {
        if (!DamageNumberDisplay.isDisplayTarget(mob) || mob.isRemoved()
                || mob.distanceToSqr(camera.getPosition()) > rangeSquared()) return false;
        if (mob.isInvisible() || mob.isInvisibleTo(minecraft.player)) { invisible++; return false; }
        if (!frustum.isVisible(mob.getBoundingBox().inflate(0.25))) { offscreen++; return false; }
        if (!clearSight(minecraft, camera.getPosition(), mob.getEyePosition())) { occluded++; return false; }
        return true;
    }

    private static boolean clearSight(Minecraft minecraft, Vec3 from, Vec3 to) {
        if (minecraft.getCameraEntity() == null) return false;
        return minecraft.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, minecraft.getCameraEntity())).getType() == HitResult.Type.MISS;
    }

    private static double rangeSquared() { return DamageNumberDisplay.VIEW_DISTANCE * DamageNumberDisplay.VIEW_DISTANCE; }

    private static void maintain(Minecraft minecraft) {
        if (currentLevel != minecraft.level) {
            clear();
            currentLevel = minecraft.level;
        }
        ACTIVE.removeIf(particle -> {
            // Resource reload may clear ParticleEngine without calling remove on its former particles.
            // Delivery and the engine's pending queue can precede the first particle tick: allow that
            // short delay so this orphan guard cannot cut the normal ballistic descent short.
            if (currentLevel != null && currentLevel.getGameTime() - particle.createdGameTime >= DamageTextParticle.LIFETIME_TICKS + 4)
                particle.remove();
            return !particle.isAlive();
        });
        int cap = minecraft.level == null || minecraft.options.particles().get() == ParticleStatus.MINIMAL
                ? 0 : DamageNumberClientConfig.maximumActive();
        while (ACTIVE.size() > cap) ACTIVE.removeFirst().remove();
    }

    private static void clear() {
        ACTIVE.forEach(DamageTextParticle::remove);
        ACTIVE.clear();
        currentLevel = null;
        if (textBuffer != null) {
            textBuffer.close();
            textBuffer = null;
            textBuffers = null;
        }
    }
}
