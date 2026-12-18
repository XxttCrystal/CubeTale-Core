package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.effect.BleedingEffect;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;

@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
final class BloodDropParticle extends TextureSheetParticle {
    @SubscribeEvent static void register(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(BleedingEffect.BLOOD_DROP.get(), sprites -> (type, level, x, y, z, vx, vy, vz) ->
                new BloodDropParticle(level, x, y, z, vx, vy, vz, sprites));
    }
    BloodDropParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, SpriteSet sprites) {
        super(level, x, y, z);
        setParticleSpeed(vx, vy + 0.04, vz);
        setColor(0.55f + random.nextFloat() * 0.25f, 0.018f, 0.045f);
        gravity = 0.85f;
        lifetime = 10 + random.nextInt(8);
        quadSize = 0.07f + random.nextFloat() * 0.04f;
        pickSprite(sprites);
    }

    @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_OPAQUE; }
}
