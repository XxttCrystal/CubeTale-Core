package com.xxttcrystal.cube_tale_magic_lib.combat.display;

import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageClassification;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageSettlement;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Common server notifications and a client callback boundary with no dedicated-server client class loads. */
public final class DamageNumberDisplay {
    public static final double VIEW_DISTANCE = 64;
    private static final InfinityRule DEFAULT_INFINITY = (target, source, amount) ->
            DamageClassification.usesForcedDamageRules(source);
    private static volatile InfinityRule infinityRule = DEFAULT_INFINITY;
    private static volatile Consumer<DamageNumberPayload> clientReceiver = payload -> {};
    private static boolean registered;
    private DamageNumberDisplay() {}

    @FunctionalInterface
    public interface InfinityRule {
        boolean isInfinity(LivingEntity target, DamageSource source, float finalDamage);
    }

    /** A presentation rule only; it never changes damage, death or critical-health behavior. */
    public static void setInfinityRule(InfinityRule rule) { infinityRule = Objects.requireNonNull(rule, "rule"); }
    public static void resetInfinityRule() { infinityRule = DEFAULT_INFINITY; }

    /** Register from client initialization. Delivery occurs on the client main thread. */
    public static void setClientReceiver(Consumer<DamageNumberPayload> receiver) {
        clientReceiver = Objects.requireNonNull(receiver, "receiver");
    }

    static void deliverToClient(DamageNumberPayload payload) { clientReceiver.accept(payload); }

    public static void register(IEventBus modBus) {
        if (registered) return;
        registered = true;
        modBus.addListener(DamageNumberDisplay::registerPayloads);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, DamageNumberDisplay::onDamage);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(DamageNumberPayload.TYPE, DamageNumberPayload.CODEC,
                DamageNumberPayload::handle);
    }

    /** Useful to integrations/tests without sending an additional notification. */
    public static Optional<DamageNumberPayload> notification(LivingDamageEvent.Post event) {
        LivingEntity target = event.getEntity();
        if (!isDisplayTarget(target) || !(target.level() instanceof ServerLevel)) return Optional.empty();
        // Post.newDamage is the actual health/reserve deduction. Absorption is already final here.
        double total = DamageSettlement.of(event).total();
        if (!(total > 0)) return Optional.empty();
        float amount = (float)Math.min(total, Float.MAX_VALUE);
        Vec3 position = new Vec3(target.getX(), target.getBoundingBox().maxY + 0.25, target.getZ());
        if (!Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z))
            return Optional.empty();
        return Optional.of(new DamageNumberPayload(target.level().dimension().location(), target.getId(),
                target.getUUID(), position, amount, DamageNumberStyle.resolve(event.getSource()),
                infinityRule.isInfinity(target, event.getSource(), amount)));
    }

    /** Every living creature: hostile, neutral and passive mobs, including modded ones. Players and armor stands are excluded. */
    public static boolean isDisplayTarget(LivingEntity target) {
        return !(target instanceof Player) && !(target instanceof ArmorStand);
    }

    private static void onDamage(LivingDamageEvent.Post event) {
        notification(event).ifPresent(payload -> {
            LivingEntity target = event.getEntity();
            ServerLevel level = (ServerLevel)target.level();
            // The NeoForge tracking getter excludes players who have not received this entity's spawn.
            for (var watcher : level.getChunkSource().chunkMap.getPlayersWatching(target)) {
                if (watcher.distanceToSqr(target) <= VIEW_DISTANCE * VIEW_DISTANCE)
                    PacketDistributor.sendToPlayer(watcher, payload);
            }
        });
    }
}
