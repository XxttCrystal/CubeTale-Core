package com.xxttcrystal.cube_tale_magic_lib.block;

import net.minecraft.core.BlockPos;
import net.neoforged.fml.loading.FMLEnvironment;

/** Opens the study screens from block code on the logical client; client classes stay behind a nested holder. */
final class StudyScreens {
    private StudyScreens() {}

    static void openCreativeStudy(BlockPos pos) {
        if (FMLEnvironment.dist.isClient()) Client.open(new com.xxttcrystal.cube_tale_magic_lib.client.learning.CreativeStudyScreen(pos));
    }

    static void openMirror(BlockPos pos) {
        if (FMLEnvironment.dist.isClient()) Client.open(new com.xxttcrystal.cube_tale_magic_lib.client.learning.MirrorScreen(pos));
    }

    static void openObservatory(BlockPos pos) {
        if (FMLEnvironment.dist.isClient()) Client.open(new com.xxttcrystal.cube_tale_magic_lib.client.learning.ObservatoryScreen(pos));
    }

    private static final class Client {
        static void open(net.minecraft.client.gui.screens.Screen screen) {
            net.minecraft.client.Minecraft.getInstance().setScreen(screen);
        }
    }
}
