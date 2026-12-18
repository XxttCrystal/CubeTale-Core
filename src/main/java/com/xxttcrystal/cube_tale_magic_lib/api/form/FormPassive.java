package com.xxttcrystal.cube_tale_magic_lib.api.form;

import net.minecraft.server.level.ServerPlayer;

public interface FormPassive {
    enum Activation { ENTER, RESTORE }
    enum Removal { CHANGE, CLEAR, DEATH, LOGOUT }

    default void onActivate(ServerPlayer player, Activation reason) {}
    default void onTick(ServerPlayer player) {}
    default void onRemove(ServerPlayer player, Removal reason) {}
}
