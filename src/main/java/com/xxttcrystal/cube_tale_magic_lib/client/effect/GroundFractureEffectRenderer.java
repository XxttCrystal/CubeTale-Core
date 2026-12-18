package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.effect.GroundFractureEffectNetwork;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.GroundFractureEffects;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.GroundFractureRenderer;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Transient standalone use of the core ground-fracture renderer. */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class GroundFractureEffectRenderer {
    private static final int MAX_EFFECTS = 16;
    private static final ArrayDeque<Live> EFFECTS = new ArrayDeque<>();
    private static ClientLevel scene;

    private record Live(GroundFractureEffectNetwork.Payload payload, long start) {}

    private GroundFractureEffectRenderer() {}

    private static void bind(ClientLevel level) {
        if (scene != level) {
            EFFECTS.clear();
            scene = level;
        }
    }

    public static void add(GroundFractureEffectNetwork.Payload payload) {
        bind(Minecraft.getInstance().level);
        if (scene == null) return;
        if (EFFECTS.size() >= MAX_EFFECTS) EFFECTS.removeFirst();
        EFFECTS.addLast(new Live(payload, scene.getGameTime()));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        bind(Minecraft.getInstance().level);
        if (scene == null) return;
        long now = scene.getGameTime();
        EFFECTS.removeIf(live -> now < live.start() || now - live.start() >= live.payload().duration());
        for (Live live : EFFECTS) {
            int age = (int)(now - live.start());
            if (age % 2 != 0) continue;
            for (int index = 0; index < live.payload().paths().size(); index++)
                GroundFractureRenderer.particles(scene, live.payload().paths().get(index), live.payload().seed() + index * 67, age);
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft minecraft = Minecraft.getInstance();
        bind(minecraft.level);
        if (scene == null || EFFECTS.isEmpty()) return;
        long now = scene.getGameTime();
        Vec3 camera = event.getCamera().getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (Live live : EFFECTS) {
            if (live.payload().centre().distanceToSqr(camera) > GroundFractureEffects.VIEW_DISTANCE * GroundFractureEffects.VIEW_DISTANCE)
                continue;
            float age = now - live.start() + partial;
            float remaining = live.payload().duration() - age;
            if (remaining <= 0) continue;
            for (int index = 0; index < live.payload().paths().size(); index++)
                GroundFractureRenderer.draw(event.getPoseStack(), camera, scene, live.payload().paths().get(index),
                        live.payload().seed() + index * 67, age, remaining);
        }
    }
}
