package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.effect.EntityAshNetwork;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.slf4j.Logger;

/** Client-owned immutable corpses. The real entity's server death, drops and removal are untouched. */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class EntityAshRenderer {
    public static final int LIFETIME = 48;
    private static final int PREPARE_TTL = 40, MAX_PREPARED = 24, MAX_CORPSES = 16, MAX_SUPPRESSED = 256;
    private static final double RANGE_SQUARED = 96 * 96;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static final Map<Long, Prepared> PREPARED = new LinkedHashMap<>();
    private static final ArrayDeque<Corpse> CORPSES = new ArrayDeque<>();
    // Retain suppression until vanilla removes the entity (dragons use a 200-tick death lifecycle).
    private static final Map<Key, Long> SUPPRESSED = new LinkedHashMap<>();
    private static final Map<ResourceLocation, RenderType> TYPES = new HashMap<>();
    private static final Set<String> UNSUPPORTED = new HashSet<>();
    private static ClientLevel effectLevel;
    private static ShaderInstance shader;

    private record Key(int id, UUID uuid) {
        boolean matches(Entity entity) { return entity.getId() == id && entity.getUUID().equals(uuid); }
    }
    private record Prepared(Key key, EntityAfterimageModel.AshSnapshot model, Vec3 origin, long at) {}
    private record Corpse(Key key, EntityAfterimageModel.AshSnapshot model, Vec3 origin, long at, long token, boolean snow) {
        AABB bounds() { return model.bounds().move(origin); }
        int lifetime() { return snow ? 16 : LIFETIME; }
        int delay() { return snow ? 0 : 8; }
    }

    private EntityAshRenderer() {}

    @EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class ModEvents {
        @SubscribeEvent
        static void registerShader(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "entity_ash"),
                    DefaultVertexFormat.POSITION_TEX_COLOR), loaded -> { shader = loaded; TYPES.clear(); });
        }
    }

    public static void receive(EntityAshNetwork.Payload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        updateLevel(level);
        if (level == null || !level.dimension().location().equals(payload.dimension()) || payload.token() == 0) return;
        Key key = new Key(payload.entityId(), payload.entityUuid());
        long now = level.getGameTime();
        switch (payload.phase()) {
            case EntityAshNetwork.PREPARE -> {
                Entity entity = level.getEntity(key.id);
                if (shader == null || !(entity instanceof LivingEntity living) || !key.matches(entity)
                        || entity.isInvisible() || suppresses(entity)
                        || entity.getBoundingBox().distanceToSqr(minecraft.gameRenderer.getMainCamera().getPosition()) > RANGE_SQUARED)
                    return;
                try {
                    var model = EntityAfterimageModel.captureAsh(living, 1);
                    if (model.isEmpty()) {
                        reportUnsupported(entity, null);
                        return;
                    }
                    AABB bounds = model.get().bounds();
                    if (!finite(bounds) || bounds.getSize() > 128) {
                        reportUnsupported(entity, null);
                        return;
                    }
                    if (PREPARED.size() >= MAX_PREPARED) PREPARED.remove(PREPARED.keySet().iterator().next());
                    PREPARED.put(payload.token(), new Prepared(key, model.get(), entity.position(), now));
                } catch (RuntimeException exception) {
                    // A foreign renderer can decline this visual without breaking packet handling or hiding the entity.
                    reportUnsupported(entity, exception);
                }
            }
            case EntityAshNetwork.COMMIT -> {
                Prepared prepared = PREPARED.remove(payload.token());
                if (prepared == null || !prepared.key.equals(key) || shader == null
                        || now < prepared.at || now - prepared.at > PREPARE_TTL) return;
                commit(new Corpse(key, prepared.model, prepared.origin, now, payload.token(), false));
            }
            case EntityAshNetwork.CANCEL -> {
                Prepared prepared = PREPARED.get(payload.token());
                if (prepared != null && prepared.key.equals(key)) PREPARED.remove(payload.token());
            }
            default -> { }
        }
    }

    private static void commit(Corpse next) {
        CORPSES.removeIf(corpse -> corpse.key.equals(next.key));
        if (CORPSES.size() >= MAX_CORPSES) CORPSES.removeFirst();
        if (SUPPRESSED.size() >= MAX_SUPPRESSED) SUPPRESSED.remove(SUPPRESSED.keySet().iterator().next());
        SUPPRESSED.put(next.key, next.at);
        CORPSES.addLast(next);
    }

    /** Client-side death variant for an entity whose own renderer retains its pose on death. */
    public static void dissolveInSnow(LivingEntity entity) {
        var mc = Minecraft.getInstance();
        updateLevel(mc.level);
        if (shader == null || mc.level == null || entity.level() != mc.level || !entity.isDeadOrDying()
                || entity.isInvisible() || SUPPRESSED.containsKey(new Key(entity.getId(), entity.getUUID()))
                || entity.getBoundingBox().distanceToSqr(mc.gameRenderer.getMainCamera().getPosition()) > RANGE_SQUARED) return;
        var key = new Key(entity.getId(), entity.getUUID());
        PREPARED.values().removeIf(entry -> entry.key.equals(key));
        EntityAfterimageModel.captureAsh(entity, 0).ifPresent(model ->
                commit(new Corpse(key, model, entity.position(), mc.level.getGameTime(), entity.getId(), true)));
    }

    private static void reportUnsupported(Entity entity, RuntimeException exception) {
        String renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity).getClass().getName();
        if (UNSUPPORTED.add(renderer)) LOGGER.warn("Cannot capture an ash model from {}; retaining ordinary death rendering", renderer, exception);
    }

    private static boolean finite(AABB bounds) {
        return Double.isFinite(bounds.minX) && Double.isFinite(bounds.minY) && Double.isFinite(bounds.minZ)
                && Double.isFinite(bounds.maxX) && Double.isFinite(bounds.maxY) && Double.isFinite(bounds.maxZ);
    }

    /**
     * A valid preparation already replaces the source with its untouched frozen texture. This closes the network
     * frame gap between vanilla hurt/death packets and the eventual commit, without blackening a surviving target.
     * UUID and level identity guard recycled network entity IDs; cancel/expiry restores ordinary rendering.
     */
    public static boolean suppresses(Entity entity) {
        if (entity.level() != effectLevel || shader == null) return false;
        Key key = new Key(entity.getId(), entity.getUUID());
        return SUPPRESSED.containsKey(key) || PREPARED.values().stream().anyMatch(prepared -> prepared.key.equals(key));
    }

    public static int activeCount() { return CORPSES.size(); }
    public static int preparedCount() { return PREPARED.size(); }
    public static int suppressedCount() { return SUPPRESSED.size(); }

    private static void updateLevel(ClientLevel level) {
        if (effectLevel != level) {
            PREPARED.clear(); CORPSES.clear(); SUPPRESSED.clear(); TYPES.clear();
            effectLevel = level;
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { updateLevel(null); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        updateLevel(level);
        if (level == null) return;
        long now = level.getGameTime();
        PREPARED.values().removeIf(prepared -> now < prepared.at || now - prepared.at > PREPARE_TTL);
        CORPSES.removeIf(corpse -> now < corpse.at || now - corpse.at >= corpse.lifetime());
        SUPPRESSED.entrySet().removeIf(entry -> {
            Entity entity = level.getEntity(entry.getKey().id);
            return entity == null || !entry.getKey().matches(entity) || now < entry.getValue();
        });
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        int particles = 0;
        for (Corpse corpse : CORPSES) {
            long age = now - corpse.at;
            if (age < corpse.delay() || corpse.bounds().distanceToSqr(camera) > RANGE_SQUARED) continue;
            RandomSource random = RandomSource.create(corpse.token * 31 + age * 7919);
            int count = Math.clamp(corpse.model.vertexCount() / 64, 5, 14);
            for (int i = 0; i < count && particles < 160; i++, particles++) {
                Vec3 point = corpse.origin.add(corpse.model.surfacePoint(random));
                var particle = minecraft.particleEngine.createParticle(corpse.snow ? ParticleTypes.SNOWFLAKE : ParticleTypes.ASH,
                        point.x, point.y, point.z, 0, 0, 0);
                if (particle != null) {
                    if (corpse.snow) {
                        particle.setColor(.96f, 1, 1);
                        particle.setParticleSpeed((random.nextDouble() - .38) * .14, .035 + random.nextDouble() * .09,
                                (random.nextDouble() - .5) * .12);
                        particle.setLifetime(12 + random.nextInt(13));
                        continue;
                    }
                    float grey = 0.12f + random.nextFloat() * 0.16f;
                    particle.setColor(grey, grey, grey);
                    particle.setParticleSpeed((random.nextDouble() - 0.5) * 0.06, 0.02 + random.nextDouble() * 0.05,
                            (random.nextDouble() - 0.5) * 0.06);
                    particle.setLifetime(15 + random.nextInt(12));
                }
            }
        }
        if (CORPSES.isEmpty() && PREPARED.isEmpty()) TYPES.clear();
    }

    private static RenderType type(ResourceLocation texture) {
        if (TYPES.size() >= 256 && !TYPES.containsKey(texture)) TYPES.clear();
        return TYPES.computeIfAbsent(texture, key -> RenderType.create(CubeTaleMagicLib.MOD_ID + "_entity_ash",
                DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 8192, false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(() -> shader))
                        .setTextureState(new RenderStateShard.TextureStateShard(key, false, false))
                        .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(RenderStateShard.COLOR_DEPTH_WRITE).createCompositeState(false)));
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft minecraft = Minecraft.getInstance();
        updateLevel(minecraft.level);
        if (minecraft.level == null || shader == null || (CORPSES.isEmpty() && PREPARED.isEmpty())) return;
        long now = minecraft.level.getGameTime();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        for (Prepared prepared : PREPARED.values()) {
            if (now < prepared.at || now - prepared.at > PREPARE_TTL) continue;
            draw(event, minecraft, camera, prepared.key, prepared.model, prepared.origin, 0, 0, false);
        }
        for (Corpse corpse : CORPSES) {
            float age = now - corpse.at + partial;
            if (age < 0 || age >= corpse.lifetime()) continue;
            draw(event, minecraft, camera, corpse.key, corpse.model, corpse.origin,
                    Math.clamp((age - corpse.delay()) / (corpse.lifetime() - corpse.delay()), 0, 1),
                    corpse.snow ? .92f : Math.clamp((age + 1) / 3, 0, 1), corpse.snow);
        }
    }

    private static void draw(RenderLevelStageEvent event, Minecraft minecraft, Vec3 camera, Key key,
                             EntityAfterimageModel.AshSnapshot model, Vec3 position, float progress, float blackening, boolean snow) {
        AABB bounds = model.bounds().move(position);
        if (bounds.distanceToSqr(camera) > RANGE_SQUARED || !event.getFrustum().isVisible(bounds)) return;
        if (minecraft.player != null && key.matches(minecraft.player) && minecraft.getCameraEntity() == minecraft.player
                && minecraft.options.getCameraType().isFirstPerson()) return;
        Vec3 origin = position.subtract(camera);
        shader.safeGetUniform("AshPose").set(event.getPoseStack().last().pose());
        shader.safeGetUniform("AshOrigin").set((float) origin.x, (float) origin.y, (float) origin.z);
        shader.safeGetUniform("AshProgress").set(progress);
        shader.safeGetUniform("AshBlackening").set(blackening);
        shader.safeGetUniform("AshSnow").set(snow ? 1f : 0f);
        var buffers = minecraft.renderBuffers().bufferSource();
        for (var part : model.parts()) {
            RenderType type = type(part.texture());
            part.model().draw(buffers.getBuffer(type), IDENTITY, Vec3.ZERO, 0xFFFFFF, 1);
            // Each frozen body's uniforms must be consumed before the next one changes them.
            buffers.endBatch(type);
        }
    }
}
