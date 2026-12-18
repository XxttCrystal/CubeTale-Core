package com.xxttcrystal.cube_tale_magic_lib.mana;

import com.mojang.serialization.Codec;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Living-entity mana. Players are always enabled; other entities explicitly opt in. */
public final class Mana {
    private static final DeferredRegister<AttachmentType<?>> REGISTER = DeferredRegister.create(
            NeoForgeRegistries.Keys.ATTACHMENT_TYPES, CubeTaleMagicLib.MOD_ID);
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Double>> CURRENT = REGISTER.register(
            "mana", () -> AttachmentType.builder(() -> -1.0).serialize(Codec.DOUBLE).copyOnDeath()
                    .sync((holder, player) -> holder == player, ByteBufCodecs.DOUBLE).build());
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Boolean>> ENABLED = REGISTER.register(
            "mana_enabled", () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL).copyOnDeath().build());
    // Only an explicit transfer can create a surplus. Removing an item that raised the cap still clamps ordinary mana.
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Double>> SURPLUS = REGISTER.register(
            "mana_surplus", () -> AttachmentType.builder(() -> 0.0).serialize(Codec.DOUBLE).copyOnDeath()
                    .sync((holder, player) -> holder == player, ByteBufCodecs.DOUBLE).build());
    /** Regeneration is applied every server tick. */
    private static final int REGEN_INTERVAL = 1;

    private Mana() {}

    public static void register(IEventBus modBus) {
        REGISTER.register(modBus);
        NeoForge.EVENT_BUS.addListener(Mana::tick);
    }

    public static boolean isEnabled(LivingEntity entity) {
        return entity instanceof Player || Boolean.TRUE.equals(entity.getExistingDataOrNull(ENABLED));
    }

    /** Non-player resource policy; changing it does not refill or discard the saved pool. */
    public static void setEnabled(LivingEntity entity, boolean enabled) {
        if (!entity.level().isClientSide && !(entity instanceof Player)) entity.setData(ENABLED, enabled);
    }

    public static double max(Player player) { return max((LivingEntity) player); }
    public static double get(Player player) { return get((LivingEntity) player); }
    public static void set(Player player, double value) { set((LivingEntity) player, value); }
    public static boolean consume(Player player, double amount) { return consume((LivingEntity) player, amount); }

    public static double max(LivingEntity player) { return Math.max(0, ModAttributes.value(player, "max_mana")); }

    public static double get(LivingEntity player) {
        Double stored = player.getExistingDataOrNull(CURRENT);
        double max = max(player), value = stored == null ? -1 : stored;
        double base = value < 0 || !Double.isFinite(value) ? max : Math.min(value, max);
        Double surplus = player.getExistingDataOrNull(SURPLUS);
        return surplus != null && Double.isFinite(surplus) && surplus > 0 ? base + surplus : base;
    }

    public static void set(LivingEntity player, double value) {
        write(player, value, false);
    }

    /** Explicitly allows transferred mana above the cap. Regeneration never increases this reserve. */
    public static void setWithOverflow(LivingEntity player, double value) {
        write(player, value, true);
    }

    private static void write(LivingEntity player, double value, boolean allowSurplus) {
        double max = max(player);
        double clamped = Double.isFinite(value) ? Math.max(0, Math.min(value, max)) : max;
        double extra = allowSurplus && Double.isFinite(value) ? Math.max(0, value - max) : 0;
        Double old = player.getExistingDataOrNull(SURPLUS);
        if (extra != (old == null ? 0 : old)) player.setData(SURPLUS, extra);
        if (clamped != player.getData(CURRENT)) player.setData(CURRENT, clamped);
    }

    /** Spends mana only if enough is available. */
    public static boolean consume(LivingEntity player, double amount) {
        if (!(amount >= 0) || !Double.isFinite(amount)) return false;
        double current = get(player);
        if (current + 1e-9 < amount) return false;
        setWithOverflow(player, current - amount);
        return true;
    }

    private static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity player) || player.level().isClientSide
                || !isEnabled(player) || player.tickCount % REGEN_INTERVAL != 0 || !player.isAlive()) return;
        double max = max(player), current = get(player);
        if (current > max) {
            // Rebalance if the ordinary cap increased while surplus mana was available.
            setWithOverflow(player, current);
            return;
        }
        double rate = Math.max(0, ModAttributes.value(player, "mana_regen"));
        set(player, current >= max ? max : current + max * rate * REGEN_INTERVAL / 20.0);
    }
}
