package com.xxttcrystal.cube_tale_magic_lib.client.animation;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.animation.PlayerAnimations;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.joml.Vector3f;
import org.slf4j.Logger;

/**
 * Client side of {@link PlayerAnimations}: loads {@code assets/<ns>/player_animations/*.json}, keeps one playing
 * animation per entity, and applies it to humanoid models after vanilla posing (third person) and to the rendered
 * hands (first person). A replaced animation stops at once; the new one fades in from the vanilla pose.
 */
public final class ClientAnimations {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static Map<ResourceLocation, PlayerAnimation> library = Map.of();
    private static final Map<Integer, Playing> PLAYING = new HashMap<>();

    /** One running animation; times are entity age ticks. */
    public record Playing(ResourceLocation id, PlayerAnimation animation, int startAge, float stoppedAt) {
        float time(LivingEntity entity, float partial) { return entity.tickCount - startAge + partial; }
    }

    private ClientAnimations() {}

    /** Loaded animation ids, for tooling and tests. */
    public static Map<ResourceLocation, PlayerAnimation> library() { return library; }

    public static Optional<Playing> playing(int entityId) { return Optional.ofNullable(PLAYING.get(entityId)); }

    public static void apply(PlayerAnimations.AnimationPayload payload) {
        var level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(payload.entityId()) instanceof LivingEntity entity)) return;
        if (payload.stop()) {
            Playing current = PLAYING.get(payload.entityId());
            if (current != null && current.id().equals(payload.animation()) && current.stoppedAt() < 0)
                PLAYING.put(payload.entityId(), new Playing(current.id(), current.animation(), current.startAge(),
                        entity.tickCount - current.startAge()));
            return;
        }
        PlayerAnimation animation = library.get(payload.animation());
        if (animation == null) {
            LOGGER.warn("Unknown player animation {}", payload.animation());
            return;
        }
        PLAYING.put(payload.entityId(), new Playing(payload.animation(), animation,
                entity.tickCount - Math.max(0, payload.elapsedTicks()), -1));
    }

    // ---------------------------------------------------------------- third person

    private static final Vector3f ROTATION = new Vector3f(), POSITION = new Vector3f();

    /** Called at the end of {@code HumanoidModel.setupAnim}. */
    public static void pose(HumanoidModel<?> model, LivingEntity entity, float ageInTicks, float netHeadYaw, float headPitch) {
        Playing playing = PLAYING.get(entity.getId());
        if (playing == null) return;
        float time = ageInTicks - playing.startAge();
        PlayerAnimation animation = playing.animation();
        float weight = animation.weight(time, playing.stoppedAt());
        if (weight <= 0) return;
        float timeline = animation.timeline(time);
        boolean leftHanded = entity.getMainArm() == HumanoidArm.LEFT;
        for (var entry : animation.bones().entrySet()) {
            PlayerAnimation.Bone bone = entry.getKey();
            PlayerAnimation.Track track = entry.getValue();
            ModelPart part = part(model, bone, leftHanded);
            if (part == null) continue;
            track.sample(timeline, ROTATION, POSITION);
            boolean mirror = leftHanded && (bone == PlayerAnimation.Bone.MAIN_ARM || bone == PlayerAnimation.Bone.OFF_ARM);
            float x = rad(ROTATION.x) + (track.followPitch() ? rad(headPitch) : 0);
            float y = rad(mirror ? -ROTATION.y : ROTATION.y) + (track.followYaw() ? rad(netHeadYaw) : 0);
            float z = rad(mirror ? -ROTATION.z : ROTATION.z);
            part.xRot += (x - part.xRot) * weight;
            part.yRot += (y - part.yRot) * weight;
            part.zRot += (z - part.zRot) * weight;
            part.x += (mirror ? -POSITION.x : POSITION.x) * weight;
            part.y += POSITION.y * weight;
            part.z += POSITION.z * weight;
        }
        model.hat.copyFrom(model.head);
    }

    @Nullable
    private static ModelPart part(HumanoidModel<?> model, PlayerAnimation.Bone bone, boolean leftHanded) {
        return switch (bone) {
            case HEAD -> model.head;
            case BODY -> model.body;
            case RIGHT_ARM -> model.rightArm;
            case LEFT_ARM -> model.leftArm;
            case RIGHT_LEG -> model.rightLeg;
            case LEFT_LEG -> model.leftLeg;
            case MAIN_ARM -> leftHanded ? model.leftArm : model.rightArm;
            case OFF_ARM -> leftHanded ? model.rightArm : model.leftArm;
        };
    }

    // ---------------------------------------------------------------- first person

    /** Applies the first-person hand track before the hand renders; the caller pushes and pops the pose. */
    public static void transformHand(PoseStack pose, LivingEntity entity, InteractionHand hand, float partial) {
        Playing playing = PLAYING.get(entity.getId());
        if (playing == null) return;
        PlayerAnimation.Track track = playing.animation().firstPerson()
                .get(hand == InteractionHand.MAIN_HAND ? PlayerAnimation.Hand.MAIN_HAND : PlayerAnimation.Hand.OFF_HAND);
        if (track == null) return;
        float time = playing.time(entity, partial);
        float weight = playing.animation().weight(time, playing.stoppedAt());
        if (weight <= 0) return;
        track.sample(playing.animation().timeline(time), ROTATION, POSITION);
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? entity.getMainArm() : entity.getMainArm().getOpposite();
        float side = arm == HumanoidArm.RIGHT ? 1 : -1;
        pose.translate(POSITION.x * side * weight, POSITION.y * weight, POSITION.z * weight);
        pose.mulPose(Axis.XP.rotationDegrees(ROTATION.x * weight));
        pose.mulPose(Axis.YP.rotationDegrees(ROTATION.y * side * weight));
        pose.mulPose(Axis.ZP.rotationDegrees(ROTATION.z * side * weight));
    }

    private static float rad(float degrees) { return degrees * ((float) Math.PI / 180F); }

    // ---------------------------------------------------------------- lifecycle

    @EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
    static final class GameEvents {
        @SubscribeEvent
        static void tick(ClientTickEvent.Post event) {
            var level = Minecraft.getInstance().level;
            if (level == null) {
                PLAYING.clear();
                return;
            }
            PLAYING.entrySet().removeIf(entry -> {
                if (!(level.getEntity(entry.getKey()) instanceof LivingEntity entity) || entity.isRemoved()) return true;
                Playing playing = entry.getValue();
                return playing.animation().finished(playing.time(entity, 0), playing.stoppedAt());
            });
        }

        @SubscribeEvent
        static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) { PLAYING.clear(); }
    }

    @EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class ModEvents {
        @SubscribeEvent
        static void reload(RegisterClientReloadListenersEvent event) { event.registerReloadListener(new Loader()); }
    }

    private static final class Loader extends SimpleJsonResourceReloadListener {
        Loader() { super(new Gson(), "player_animations"); }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
            Map<ResourceLocation, PlayerAnimation> loaded = new HashMap<>();
            files.forEach((id, json) -> {
                try {
                    loaded.put(id, PlayerAnimation.parse(GsonHelper.convertToJsonObject(json, "animation")));
                } catch (RuntimeException error) {
                    LOGGER.error("Bad player animation {}: {}", id, error.getMessage());
                }
            });
            library = Map.copyOf(loaded);
            LOGGER.info("Loaded {} player animations", library.size());
        }
    }
}
