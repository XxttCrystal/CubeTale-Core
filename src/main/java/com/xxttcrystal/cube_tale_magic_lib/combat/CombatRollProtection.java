package com.xxttcrystal.cube_tale_magic_lib.combat;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Server-owned protection window, shared with the player skin renderer via entity attachment sync. */
public final class CombatRollProtection {
    public static final int PROTECTION_TICKS = 4;
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(
            NeoForgeRegistries.Keys.ATTACHMENT_TYPES, CubeTaleMagicLib.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Long>> PROTECTED_UNTIL = ATTACHMENTS.register(
            "roll_protected_until", () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Long>> LAST_ROLL = ATTACHMENTS.register(
            "last_accepted_roll", () -> AttachmentType.builder(() -> Long.MIN_VALUE).build());

    private CombatRollProtection() {}

    public static void register(IEventBus bus) {
        ATTACHMENTS.register(bus);
        bus.addListener((FMLCommonSetupEvent event) -> {
            if (ModList.get().isLoaded("combat_roll")) event.enqueueWork(Interop::register);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player && ModList.get().isLoaded("combat_roll")) interrupt(player);
        });
    }

    public static boolean canBegin(ServerPlayer player, int rollDuration) {
        if (!player.isAlive() || player.isSpectator()) return false;
        Long last = player.getExistingDataOrNull(LAST_ROLL);
        // Combat Roll's client cannot start another roll until its current animation has finished.
        return last == null || player.server.getTickCount() - last > Math.max(rollDuration, PROTECTION_TICKS);
    }

    public static long remaining(Player player) {
        Long until = player.getExistingDataOrNull(PROTECTED_UNTIL);
        return until == null ? 0 : Math.clamp(until - player.level().getGameTime(), 0, PROTECTION_TICKS);
    }

    public static void interrupt(ServerPlayer player) {
        Interop.setTicks(player, 0);
        if (player.hasData(PROTECTED_UNTIL)) player.removeData(PROTECTED_UNTIL);
    }

    // Keep optional Combat Roll classes out of shared client/render code and unloaded without the mod.
    private static final class Interop {
        private static void register() {
            net.combat_roll.api.event.ServerSideRollEvents.PLAYER_START_ROLLING.register((player, velocity) -> {
                setTicks(player, PROTECTION_TICKS);
                player.setData(LAST_ROLL, (long) player.server.getTickCount());
                player.setData(PROTECTED_UNTIL, player.level().getGameTime() + PROTECTION_TICKS);
            });
        }

        private static void setTicks(ServerPlayer player, int ticks) {
            if (player instanceof net.combat_roll.api.RollInvulnerable roll) roll.setRollInvulnerableTicks(ticks);
        }
    }
}
