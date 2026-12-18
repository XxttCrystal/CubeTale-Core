package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.xxttcrystal.cube_tale_magic_lib.api.effect.CameraShake;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ViewportEvent;

public final class CameraShakeRenderer {
    public static void apply(ViewportEvent.ComputeCameraAngles event, CameraShake shake, double ageTicks, int seed) {
        var offset = shake.sample(ageTicks, seed, Minecraft.getInstance().options.screenEffectScale().get());
        apply(event, offset);
    }

    public static void apply(ViewportEvent.ComputeCameraAngles event, CameraShake.Offset offset) {
        event.setYaw(event.getYaw() + offset.yaw());
        event.setPitch(event.getPitch() + offset.pitch());
        event.setRoll(event.getRoll() + offset.roll());
    }

    private CameraShakeRenderer() {}
}
