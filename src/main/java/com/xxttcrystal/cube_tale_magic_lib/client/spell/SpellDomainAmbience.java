package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellVolume;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.DomainPresentation;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Looping domain ambience driven by the renderer's snapshots. A listener inside a volume hears the non-positional
 * inside loop; outside, the outside loop is emitted from the nearest boundary point and attenuates by distance. The two
 * cross-fade over {@link #CROSSFADE} blocks around the boundary, follow the visual lifetime fade and keep fading after
 * the server removes the area.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class SpellDomainAmbience {
    /** Closest domains that may hold sound channels at once. */
    private static final int MAX_AUDIBLE = 4;
    /** Domains beyond this boundary distance release their channels; keep it above the outside loop's attenuation. */
    private static final double RANGE = 32;
    private static final double CROSSFADE = 2;
    private static final int FADE_IN_TICKS = 10, FADE_OUT_TICKS = 15, RETRY_TICKS = 40;
    private static final Map<UUID, Ambience> ACTIVE = new HashMap<>();

    private SpellDomainAmbience() {}

    /** Inside or outside loop instances currently held, for focused client checks. */
    public static int playingCount(boolean inside) {
        int count = 0;
        for (Ambience ambience : ACTIVE.values()) if ((inside ? ambience.inside : ambience.outside) != null) count++;
        return count;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }

    public static void clear() {
        ACTIVE.values().forEach(Ambience::release);
        ACTIVE.clear();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) { clear(); return; }
        long now = minecraft.level.getGameTime();
        Vec3 listener = minecraft.gameRenderer.getMainCamera().getPosition();
        List<Candidate> candidates = new ArrayList<>();
        for (SpellDomainRenderer.Live live : SpellDomainRenderer.live()) {
            var visual = live.snapshot().visual();
            if (visual.insideSound() == null && visual.outsideSound() == null) continue;
            double distance = signedDistance(live.snapshot(), listener);
            if (distance <= RANGE) candidates.add(new Candidate(live, distance));
        }
        candidates.sort(Comparator.comparingDouble(Candidate::distance));
        Set<UUID> audible = new HashSet<>();
        // Overlapping domains with the same inside loop would only stack one recording; keep the deepest.
        Set<ResourceLocation> insideTaken = new HashSet<>();
        for (Candidate candidate : candidates.subList(0, Math.min(MAX_AUDIBLE, candidates.size()))) {
            var snapshot = candidate.live().snapshot();
            audible.add(snapshot.id());
            Ambience ambience = ACTIVE.computeIfAbsent(snapshot.id(), id -> new Ambience(snapshot.visual().seed(), now));
            ResourceLocation inside = snapshot.visual().insideSound();
            boolean ownsInside = inside != null && insideTaken.add(inside);
            float life = lifeFade(candidate.live(), now) * ambience.fadeIn(now);
            float weight = (float) Mth.clamp(0.5 - candidate.distance() / CROSSFADE, 0, 1);
            ambience.update(minecraft, now, ownsInside ? inside : null,
                    life * Mth.sin(weight * Mth.HALF_PI), snapshot.visual().outsideSound(),
                    life * Mth.cos(weight * Mth.HALF_PI), nearestBoundary(snapshot, listener));
        }
        var iterator = ACTIVE.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (audible.contains(entry.getKey())) continue;
            if (entry.getValue().fadeOut()) {
                entry.getValue().release();
                iterator.remove();
            }
        }
    }

    private record Candidate(SpellDomainRenderer.Live live, double distance) {}

    private static float lifeFade(SpellDomainRenderer.Live live, long now) {
        return Math.min(1, live.remaining(now, 0) / 10);
    }

    /** Positive outside the volume, negative (minus the depth to the nearest face) inside it. */
    static double signedDistance(DomainPresentation.Snapshot snapshot, Vec3 point) {
        SpellVolume volume = snapshot.volume();
        Vec3 local = point.subtract(snapshot.anchor());
        double dy = Math.max(-local.y, local.y - volume.height());
        double horizontal;
        if (volume.shape() == SpellVolume.Shape.BOX) {
            double dx = Math.abs(local.x) - volume.width() / 2, dz = Math.abs(local.z) - volume.depth() / 2;
            double outside = Math.sqrt(Math.max(dx, 0) * Math.max(dx, 0) + Math.max(dz, 0) * Math.max(dz, 0));
            horizontal = outside > 0 ? outside : Math.max(dx, dz);
        } else {
            horizontal = Math.sqrt(local.x * local.x + local.z * local.z) - volume.radius();
        }
        if (horizontal > 0 && dy > 0) return Math.sqrt(horizontal * horizontal + dy * dy);
        return Math.max(horizontal, dy);
    }

    /** Nearest point on the volume surface; from inside, the point on the closest face. */
    static Vec3 nearestBoundary(DomainPresentation.Snapshot snapshot, Vec3 point) {
        SpellVolume volume = snapshot.volume();
        Vec3 local = point.subtract(snapshot.anchor());
        double y = Mth.clamp(local.y, 0, volume.height());
        double x, z;
        if (volume.shape() == SpellVolume.Shape.BOX) {
            double halfW = volume.width() / 2, halfD = volume.depth() / 2;
            x = Mth.clamp(local.x, -halfW, halfW);
            z = Mth.clamp(local.z, -halfD, halfD);
            if (x == local.x && z == local.z && y == local.y) {
                // Inside: snap to the closest of the four sides or the floor/ceiling.
                double toX = halfW - Math.abs(x), toZ = halfD - Math.abs(z), toY = Math.min(y, volume.height() - y);
                if (toX <= toZ && toX <= toY) x = Math.copySign(halfW, x);
                else if (toZ <= toY) z = Math.copySign(halfD, z);
                else y = y < volume.height() / 2 ? 0 : volume.height();
            }
        } else {
            double length = Math.sqrt(local.x * local.x + local.z * local.z);
            double radius = volume.radius();
            boolean insideXZ = length <= radius;
            double toSide = radius - length, toY = Math.min(y, volume.height() - y);
            if (insideXZ && y == local.y && toY < toSide) {
                x = local.x;
                z = local.z;
                y = y < volume.height() / 2 ? 0 : volume.height();
            } else if (length < 1.0E-6) {
                x = y == local.y ? radius : 0;
                z = 0;
            } else {
                double scale = insideXZ && y == local.y ? radius / length : Math.min(1, radius / length);
                x = local.x * scale;
                z = local.z * scale;
            }
        }
        return snapshot.anchor().add(x, y, z);
    }

    /** Both loops of one domain; channels start lazily and restart when the sound engine dropped them. */
    private static final class Ambience {
        private final float pitch;
        private final long created;
        @Nullable private Loop inside, outside;
        private long insideRetry = Long.MIN_VALUE, outsideRetry = Long.MIN_VALUE;
        private int fadeOutTicks = -1;

        Ambience(int seed, long now) {
            // Overlapping copies of one recording would comb-filter at identical pitch.
            this.pitch = 1 + ((seed & 0xFF) / 255f - 0.5f) * 0.06f;
            this.created = now;
        }

        float fadeIn(long now) { return Math.clamp((now - created + 1) / (float) FADE_IN_TICKS, 0, 1); }

        void update(Minecraft minecraft, long now, @Nullable ResourceLocation insideId, float insideVolume,
                    @Nullable ResourceLocation outsideId, float outsideVolume, Vec3 boundary) {
            fadeOutTicks = -1;
            inside = drive(minecraft, now, inside, insideId, insideVolume, null, true);
            outside = drive(minecraft, now, outside, outsideId, outsideVolume, boundary, false);
        }

        /** Silent loops release their channel; a loop the engine dropped waits {@link #RETRY_TICKS} to restart. */
        @Nullable
        private Loop drive(Minecraft minecraft, long now, @Nullable Loop loop, @Nullable ResourceLocation id,
                           float volume, @Nullable Vec3 position, boolean inner) {
            if (loop != null && (id == null || volume <= 0 || !id.equals(loop.getLocation()))) {
                loop.finish();
                loop = null;
            } else if (loop != null && !minecraft.getSoundManager().isActive(loop)) {
                // Category muted, resource reload or no free channel.
                loop.finish();
                loop = null;
                if (inner) insideRetry = now + RETRY_TICKS; else outsideRetry = now + RETRY_TICKS;
            }
            if (loop == null && id != null && volume > 0 && (inner ? insideRetry : outsideRetry) <= now) {
                loop = new Loop(id, pitch, inner);
                loop.set(volume, position);
                minecraft.getSoundManager().play(loop);
                return loop;
            }
            if (loop != null) loop.set(volume, position);
            return loop;
        }

        /** Returns true once the removal fade has finished. */
        boolean fadeOut() {
            if (fadeOutTicks < 0) fadeOutTicks = FADE_OUT_TICKS;
            fadeOutTicks--;
            float scale = Math.max(0, fadeOutTicks) / (float) FADE_OUT_TICKS;
            if (inside != null) inside.scale(scale);
            if (outside != null) outside.scale(scale);
            return fadeOutTicks <= 0;
        }

        void release() {
            if (inside != null) inside.finish();
            if (outside != null) outside.finish();
            inside = outside = null;
        }
    }

    /** A looping instance whose gain and position the ambience writes every client tick. */
    private static final class Loop extends AbstractTickableSoundInstance {
        private float target;
        private boolean finished;

        Loop(ResourceLocation id, float pitch, boolean relative) {
            super(SoundEvent.createVariableRangeEvent(id), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.looping = true;
            this.delay = 0;
            this.pitch = pitch;
            this.relative = relative;
            this.attenuation = relative ? Attenuation.NONE : Attenuation.LINEAR;
        }

        void set(float volume, @Nullable Vec3 position) {
            target = Math.max(0, volume);
            this.volume = target;
            if (position != null) {
                this.x = position.x;
                this.y = position.y;
                this.z = position.z;
            }
        }

        void scale(float factor) { this.volume = target * factor; }

        void finish() { finished = true; }

        // The crossfade and fades routinely reach zero; the channel must survive them.
        @Override public boolean canStartSilent() { return true; }

        @Override
        public void tick() {
            if (finished) stop();
        }
    }
}
