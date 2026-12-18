package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.StudyNetwork;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Runs the study screens' server requests as the packet handlers would, with the same block and reach checks. */
final class StudyNetworkAccess {
    private StudyNetworkAccess() {}

    static void study(ServerPlayer player, BlockPos pos, StudyNetwork.StudyAction action, @Nullable ResourceLocation spell) {
        StudyNetwork.apply(player, new StudyNetwork.StudyPayload(pos, action, Optional.ofNullable(spell)));
    }

    static void loadout(ServerPlayer player, BlockPos pos, StudyNetwork.LoadoutAction action, int slot, @Nullable ResourceLocation spell) {
        StudyNetwork.apply(player, new StudyNetwork.LoadoutPayload(pos, action, slot, Optional.ofNullable(spell)));
    }

    static void reveal(ServerPlayer player, BlockPos pos, ResourceLocation spell) {
        StudyNetwork.apply(player, new StudyNetwork.RevealPayload(pos, spell));
    }
}
