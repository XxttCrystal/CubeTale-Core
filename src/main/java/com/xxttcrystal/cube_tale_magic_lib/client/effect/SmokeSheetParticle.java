package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.SmokeSheetOptions;
import com.xxttcrystal.cube_tale_magic_lib.effect.EffectParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import org.joml.Quaternionf;

/** Own age-animated horizontal double-sided sheets, with exact caller tint, scale and motion and a gentle yaw. */
public final class SmokeSheetParticle extends TextureSheetParticle {
    private static int created, rendered;
    private final SmokeSheetOptions options;
    private final SpriteSet sprites;
    private final float rotationSpeed;

    private SmokeSheetParticle(ClientLevel level, double x, double y, double z,
                               double vx, double vy, double vz, SmokeSheetOptions options, SpriteSet sprites) {
        // The velocity-bearing Particle constructor randomizes motion. Start without it and assign exact velocity.
        super(level, x, y, z);
        this.options = options;
        this.sprites = sprites;
        this.lifetime = options.lifetime();
        this.quadSize = options.size();
        this.gravity = 0;
        this.friction = 0.94f;
        this.hasPhysics = false;
        setParticleSpeed(vx, vy, vz);
        setColor((options.rgb() >> 16 & 255) / 255f, (options.rgb() >> 8 & 255) / 255f, (options.rgb() & 255) / 255f);
        setAlpha(options.opacityAt(0));
        this.roll = this.oRoll = random.nextFloat() * (float) (Math.PI * 2);
        this.rotationSpeed = (random.nextBoolean() ? 1 : -1) * (0.01f + random.nextFloat() * 0.02f);
        setSpriteFromAge(sprites);
        created++;
    }

    public static int createdCount() { return created; }
    public static int renderedCount() { return rendered; }

    @Override public void render(VertexConsumer consumer, Camera camera, float partialTick) {
        float yaw = Mth.lerp(partialTick, oRoll, roll);
        // The sheet stays horizontal as the viewer moves, unlike a camera-facing smoke billboard.
        // Opposing faces make the cloud visible both from the ground and from above.
        renderRotatedQuad(consumer, camera, new Quaternionf().rotateY(yaw).rotateX(-Mth.HALF_PI), partialTick);
        renderRotatedQuad(consumer, camera, new Quaternionf().rotateY(yaw - Mth.PI).rotateX(Mth.HALF_PI), partialTick);
        rendered++;
    }

    @Override public float getQuadSize(float partialTick) { return options.radiusAt(age + partialTick); }

    @Override public void tick() {
        oRoll = roll;
        super.tick();
        if (age >= lifetime) { remove(); return; }
        roll += rotationSpeed;
        setAlpha(options.opacityAt(age));
        setSpriteFromAge(sprites);
    }

    @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }

    public SmokeSheetOptions options() { return options; }

    /** Observes the actual particle values, not just the requested parameters. Useful to effect editors and tests. */
    public record State(int rgb, float alpha, float radius, int age, int lifetime, Vec3 position, Vec3 velocity,
                        float roll, ResourceLocation sprite, boolean alive) {}

    public State state() {
        int rgb = Math.round(rCol * 255) << 16 | Math.round(gCol * 255) << 8 | Math.round(bCol * 255);
        return new State(rgb, alpha, getQuadSize(0), age, lifetime, new Vec3(x, y, z), new Vec3(xd, yd, zd),
                roll, sprite.contents().name(), isAlive());
    }

    public static final class Provider implements ParticleProvider<SmokeSheetOptions> {
        private final SpriteSet sprites;
        public Provider(SpriteSet sprites) { this.sprites = sprites; }
        @Override public Particle createParticle(SmokeSheetOptions options, ClientLevel level, double x, double y,
                                                double z, double vx, double vy, double vz) {
            return new SmokeSheetParticle(level, x, y, z, vx, vy, vz, options, sprites);
        }
    }

    @EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class ModEvents {
        @SubscribeEvent static void register(RegisterParticleProvidersEvent event) {
            event.registerSpriteSet(EffectParticles.SMOKE_SHEET.get(), Provider::new);
        }
    }
}
