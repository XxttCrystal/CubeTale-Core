package com.xxttcrystal.cube_tale_magic_lib.client.animation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * One parsed {@code player_animations} JSON file. Third-person tracks pose humanoid model parts; first-person tracks
 * move the rendered hands. See {@code docs/ANIMATIONS.md} for the format.
 *
 * @param length ticks of the main timeline; a non-looping animation then fades out over {@code fadeOut}
 * @param loop restart after {@code length} until stopped
 * @param fadeIn ticks blending in from the vanilla pose
 * @param fadeOut ticks blending back to the vanilla pose when finished or stopped
 */
public record PlayerAnimation(int length, boolean loop, int fadeIn, int fadeOut, Map<Bone, Track> bones,
                              Map<Hand, Track> firstPerson) {
    /** Model parts. {@code MAIN_ARM}/{@code OFF_ARM} follow the entity's main arm and are mirrored for left-handers. */
    public enum Bone { HEAD, BODY, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG, MAIN_ARM, OFF_ARM }

    public enum Hand { MAIN_HAND, OFF_HAND }

    public enum Easing {
        LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT;

        float apply(float t) {
            return switch (this) {
                case LINEAR -> t;
                case EASE_IN -> t * t * t;
                case EASE_OUT -> 1 - (1 - t) * (1 - t) * (1 - t);
                case EASE_IN_OUT -> (float) (0.5 - 0.5 * Math.cos(Math.PI * t));
            };
        }
    }

    /** Rotation in degrees and position offset (model pixels for bones, blocks for first-person hands). */
    public record Keyframe(float tick, Vector3f rotation, Vector3f position, Easing easing) {}

    /**
     * @param followPitch add the head pitch to the x rotation (an arm pointing forward follows the view up and down)
     * @param followYaw add the head yaw relative to the body to the y rotation
     */
    public record Track(List<Keyframe> frames, boolean followPitch, boolean followYaw) {
        /** Interpolated rotation into {@code rotation} and position into {@code position} at {@code tick}. */
        void sample(float tick, Vector3f rotation, Vector3f position) {
            Keyframe first = frames.getFirst(), last = frames.getLast();
            if (tick <= first.tick() || frames.size() == 1) {
                rotation.set(first.rotation());
                position.set(first.position());
                return;
            }
            if (tick >= last.tick()) {
                rotation.set(last.rotation());
                position.set(last.position());
                return;
            }
            for (int i = 1; i < frames.size(); i++) {
                Keyframe b = frames.get(i);
                if (tick > b.tick()) continue;
                Keyframe a = frames.get(i - 1);
                float span = b.tick() - a.tick();
                float t = span <= 0 ? 1 : b.easing().apply(Mth.clamp((tick - a.tick()) / span, 0, 1));
                a.rotation().lerp(b.rotation(), t, rotation);
                a.position().lerp(b.position(), t, position);
                return;
            }
        }
    }

    /** Blend weight 0..1 at {@code time} ticks since start; {@code stoppedAt} is the stop time or a negative value. */
    public float weight(float time, float stoppedAt) {
        float weight = fadeIn > 0 ? Mth.clamp(time / fadeIn, 0, 1) : 1;
        if (!loop && time > length) weight *= fadeOut > 0 ? Mth.clamp(1 - (time - length) / fadeOut, 0, 1) : 0;
        if (stoppedAt >= 0) weight *= fadeOut > 0 ? Mth.clamp(1 - (time - stoppedAt) / fadeOut, 0, 1) : 0;
        return weight;
    }

    /** Whether the animation no longer affects the pose. */
    public boolean finished(float time, float stoppedAt) {
        if (stoppedAt >= 0 && time >= stoppedAt + fadeOut) return true;
        return !loop && time >= length + fadeOut;
    }

    /** Timeline position: wraps for loops, clamped otherwise. */
    public float timeline(float time) {
        if (loop && length > 0) return time % length;
        return Math.min(time, length);
    }

    // ---------------------------------------------------------------- parsing

    public static PlayerAnimation parse(JsonObject json) {
        int length = GsonHelper.getAsInt(json, "length");
        if (length < 1) throw new IllegalArgumentException("length must be >= 1");
        boolean loop = GsonHelper.getAsBoolean(json, "loop", false);
        int fadeIn = Math.max(0, GsonHelper.getAsInt(json, "fade_in", 0));
        int fadeOut = Math.max(0, GsonHelper.getAsInt(json, "fade_out", 0));
        Map<Bone, Track> bones = new EnumMap<>(Bone.class);
        JsonObject boneJson = GsonHelper.getAsJsonObject(json, "bones", new JsonObject());
        for (var entry : boneJson.entrySet())
            bones.put(Bone.valueOf(entry.getKey().toUpperCase(Locale.ROOT)), track(entry.getValue()));
        Map<Hand, Track> hands = new EnumMap<>(Hand.class);
        JsonObject handJson = GsonHelper.getAsJsonObject(json, "first_person", new JsonObject());
        for (var entry : handJson.entrySet())
            hands.put(Hand.valueOf(entry.getKey().toUpperCase(Locale.ROOT)), track(entry.getValue()));
        return new PlayerAnimation(length, loop, fadeIn, fadeOut, Map.copyOf(bones), Map.copyOf(hands));
    }

    private static Track track(JsonElement element) {
        JsonObject json = GsonHelper.convertToJsonObject(element, "track");
        List<Keyframe> frames = new ArrayList<>();
        for (JsonElement frame : GsonHelper.getAsJsonArray(json, "keyframes")) {
            JsonObject f = GsonHelper.convertToJsonObject(frame, "keyframe");
            frames.add(new Keyframe(GsonHelper.getAsFloat(f, "tick"), vector(f, "rotation"), vector(f, "position"),
                    Easing.valueOf(GsonHelper.getAsString(f, "easing", "linear").toUpperCase(Locale.ROOT))));
        }
        if (frames.isEmpty()) throw new IllegalArgumentException("a track needs at least one keyframe");
        frames.sort(Comparator.comparingDouble(Keyframe::tick));
        return new Track(List.copyOf(frames), GsonHelper.getAsBoolean(json, "follow_pitch", false),
                GsonHelper.getAsBoolean(json, "follow_yaw", false));
    }

    private static Vector3f vector(JsonObject json, String key) {
        if (!json.has(key)) return new Vector3f();
        JsonArray array = GsonHelper.getAsJsonArray(json, key);
        if (array.size() != 3) throw new IllegalArgumentException(key + " needs three numbers");
        return new Vector3f(array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat());
    }
}
