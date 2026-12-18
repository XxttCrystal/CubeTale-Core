package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellForm;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellNetwork;
import java.util.Collection;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Client mirror of own cooldowns, charges and chain, plus chant markers of every tracked caster. */
public final class ClientSpellState {
    private static final Map<Integer, Marker> MARKERS = new HashMap<>();
    private static final ArrayDeque<Flash> FLASHES = new ArrayDeque<>();
    /** Lifetime of an instant spell's indicator flash. */
    public static final int FLASH_TICKS = 8;
    private static final int MAX_FLASHES = 64;
    private static final Map<ResourceLocation, CooldownView> SPELL_COOLDOWNS = new HashMap<>();
    private static final Map<ResourceLocation, CooldownView> CHAIN_COOLDOWNS = new HashMap<>();
    private static final Map<ResourceLocation, ChargeView> CHARGES = new HashMap<>();
    private static final Map<ResourceLocation, Integer> SPELL_FORMS = new HashMap<>();
    /** Game time at which a spell's cooldown ran out, for the ready flash. */
    private static final Map<ResourceLocation, Long> READY = new HashMap<>();
    private static final Set<ResourceLocation> READY_PENDING = new HashSet<>();
    /** Length of the ready flash: two pulses. */
    public static final int READY_FLASH_TICKS = 12;
    private static int readySounds;
    @Nullable
    private static SpellNetwork.ChainView chain, companion;
    private static long chainReceived;

    private ClientSpellState() {}

    /** A chant in progress. Progress is extrapolated from the last server marker. */
    public record Marker(int entityId, int castId, Spell spell, float progress, float speed, float chantLength,
                         SpellTarget target, long received, Optional<Vec3> aimPoint, float aimYaw, int formIndex) {
        public Marker(int entityId, int castId, Spell spell, float progress, float speed, float chantLength,
                      SpellTarget target, long received, Optional<Vec3> aimPoint, float aimYaw) {
            this(entityId, castId, spell, progress, speed, chantLength, target, received, aimPoint, aimYaw, 0);
        }
        public Marker(int entityId, int castId, Spell spell, float progress, float speed, float chantLength,
                      SpellTarget target, long received) {
            this(entityId, castId, spell, progress, speed, chantLength, target, received, Optional.empty(), 0);
        }
        public double progressAt(long gameTime, float partialTick) {
            double value = progress + speed * Math.max(0, gameTime - received + partialTick);
            if (chantLength > 0 && spell.properties().mode() != CastMode.CONTINUOUS) value = Math.min(value, chantLength);
            return value;
        }

        /** 0..1 against the effective chant length; unlimited channels report 1. */
        public double ratioAt(long gameTime, float partialTick) {
            return chantLength <= 0 ? 1 : Math.min(1, progressAt(gameTime, partialTick) / chantLength);
        }
    }

    /** An instant spell's indicators shown once where and how the caster stood when it resolved. */
    public record Flash(int entityId, Spell spell, Vec3 feet, float yaw, long received, Optional<Vec3> aimPoint, SpellTarget target,
                        int formIndex) {
        public Flash(int entityId, Spell spell, Vec3 feet, float yaw, long received, Optional<Vec3> aimPoint, SpellTarget target) {
            this(entityId, spell, feet, yaw, received, aimPoint, target, 0);
        }
        public Flash(int entityId, Spell spell, Vec3 feet, float yaw, long received) {
            this(entityId, spell, feet, yaw, received, Optional.empty(), SpellTarget.NONE);
        }
        /** 1 when received, fading to 0 over {@link #FLASH_TICKS}. */
        public float alphaAt(long gameTime, float partialTick) {
            return Math.max(0, 1 - (gameTime - received + partialTick) / FLASH_TICKS);
        }
    }

    public record CooldownView(int remaining, int total, long received) {
        public int remainingAt(long gameTime) { return (int) Math.max(0, remaining - (gameTime - received)); }
        public float fractionAt(long gameTime) { return total <= 0 ? 0 : remainingAt(gameTime) / (float) total; }
    }

    /** A server snapshot; counts and the next recharge are extrapolated for display only. */
    public record ChargeView(int current, int max, int remaining, int total, int intervalRemaining,
                             int intervalTotal, long received) {
        public int currentAt(long gameTime) {
            if (current >= max) return max;
            long elapsed = Math.max(0, gameTime - received);
            if (elapsed < remaining) return current;
            if (total <= 0) return max;
            return (int) Math.min(max, current + 1L + (elapsed - remaining) / total);
        }

        public int remainingAt(long gameTime) {
            if (currentAt(gameTime) >= max || total <= 0) return 0;
            long elapsed = Math.max(0, gameTime - received);
            return elapsed < remaining ? (int) (remaining - elapsed) : total - (int) ((elapsed - remaining) % total);
        }

        public int intervalRemainingAt(long gameTime) {
            return (int) Math.max(0, intervalRemaining - Math.max(0, gameTime - received));
        }

        /** 0..1 progress toward the next layer; a full spell has no recharge bar. */
        public float recoveryProgressAt(long gameTime) {
            return total <= 0 || currentAt(gameTime) >= max ? 0 : 1 - remainingAt(gameTime) / (float) total;
        }

        private Optional<CooldownView> blockingCooldownAt(long gameTime) {
            int interval = intervalRemainingAt(gameTime);
            int recovery = currentAt(gameTime) <= 0 ? remainingAt(gameTime) : 0;
            int ticks = Math.max(interval, recovery);
            return ticks <= 0 ? Optional.empty() : Optional.of(new CooldownView(ticks,
                    interval >= recovery ? intervalTotal : total, gameTime));
        }
    }

    public static void applyState(SpellNetwork.StatePayload payload) {
        long now = gameTime();
        // A cooldown the server dropped right as it ran out also counts as ready (the client tick may lag by a tick).
        var incoming = payload.cooldowns().stream().filter(c -> !c.chain()).map(SpellNetwork.Cooldown::id).toList();
        SPELL_COOLDOWNS.forEach((id, view) -> {
            if (!incoming.contains(id) && view.remainingAt(now) <= 1) markReady(id, now);
        });
        SPELL_COOLDOWNS.clear();
        CHAIN_COOLDOWNS.clear();
        for (var cooldown : payload.cooldowns()) {
            (cooldown.chain() ? CHAIN_COOLDOWNS : SPELL_COOLDOWNS).put(cooldown.id(),
                    new CooldownView(cooldown.remaining(), cooldown.total(), now));
        }
        // Recharge flashes follow authoritative count increases. Extrapolating the same deadline and then receiving
        // its server update must not flash twice; cast intervals ending do not count as a restored charge.
        Set<ResourceLocation> incomingCharges = new HashSet<>();
        for (var charge : payload.charges()) {
            incomingCharges.add(charge.id());
            ChargeView previous = CHARGES.get(charge.id());
            if (previous != null && charge.current() > previous.current()) markReady(charge.id(), now);
        }
        CHARGES.forEach((id, previous) -> {
            // A pool removed well before its deadline was explicitly reset, rather than naturally recharged.
            if (!incomingCharges.contains(id) && previous.current() < previous.max() && previous.remainingAt(now) <= 1)
                markReady(id, now);
        });
        CHARGES.clear();
        for (var charge : payload.charges()) {
            CHARGES.put(charge.id(), new ChargeView(charge.current(), charge.max(), charge.rechargeRemaining(), charge.rechargeTotal(),
                    charge.intervalRemaining(), charge.intervalTotal(), now));
        }
        SPELL_FORMS.clear();
        for (var form : payload.forms()) SPELL_FORMS.put(form.spell(), Math.max(0, form.form()));
        chain = payload.chain().orElse(null);
        companion = payload.companion().orElse(null);
        chainReceived = now;
        SpellChainHud.sync(chain, companion, now);
    }

    public static void applyMarker(SpellNetwork.MarkerPayload payload) {
        Spell spell = Spells.REGISTRY.get(payload.spell());
        if (spell == null) return;
        MARKERS.put(payload.entityId(), new Marker(payload.entityId(), payload.castId(), spell, payload.progress(),
                payload.speed(), payload.chantLength(), payload.target(), gameTime(), payload.aimPoint(), payload.aimYaw(),
                com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellForms.clamp(spell, payload.formIndex())));
    }

    public static void applyFlash(SpellNetwork.IndicatorFlashPayload payload) {
        Spell spell = Spells.REGISTRY.get(payload.spell());
        if (spell == null) return;
        if (FLASHES.size() >= MAX_FLASHES) FLASHES.removeFirst();
        FLASHES.addLast(new Flash(payload.entityId(), spell, new Vec3(payload.x(), payload.y(), payload.z()), payload.yaw(),
                gameTime(), payload.aimPoint(), payload.target(),
                com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellForms.clamp(spell, payload.formIndex())));
    }

    public static Collection<Flash> flashes() { return Collections.unmodifiableCollection(FLASHES); }

    public static void applyMarkerEnd(SpellNetwork.MarkerEndPayload payload) {
        Marker marker = MARKERS.get(payload.entityId());
        if (marker != null && marker.castId() == payload.castId()) MARKERS.remove(payload.entityId());
    }

    public static Optional<Marker> marker(Entity entity) {
        Marker marker = MARKERS.get(entity.getId());
        return Optional.ofNullable(marker);
    }

    public static Collection<Marker> markers() { return Collections.unmodifiableCollection(MARKERS.values()); }

    /** Time until the spell can be used: ordinary cooldown, cast interval, or the first missing charge. */
    public static Optional<CooldownView> cooldown(ResourceLocation spell) {
        long now = gameTime();
        Optional<CooldownView> normal = Optional.ofNullable(SPELL_COOLDOWNS.get(spell))
                .filter(view -> view.remainingAt(now) > 0);
        Optional<CooldownView> charge = charges(spell).flatMap(view -> view.blockingCooldownAt(now));
        if (normal.isEmpty()) return charge;
        return charge.filter(view -> view.remainingAt(now) > normal.get().remainingAt(now)).or(() -> normal);
    }

    /** Full charges are omitted from state packets, so registered charge spells default to their maximum. */
    public static Optional<ChargeView> charges(ResourceLocation spell) {
        ChargeView view = CHARGES.get(spell);
        if (view != null) return Optional.of(view);
        Spell value = Spells.REGISTRY.get(spell);
        if (value == null || !value.properties().hasCharges()) return Optional.empty();
        int max = value.properties().maxCharges();
        return Optional.of(new ChargeView(max, max, 0, 0, 0, 0, gameTime()));
    }

    public static Optional<CooldownView> chainCooldown(ResourceLocation chainId) { return Optional.ofNullable(CHAIN_COOLDOWNS.get(chainId)); }

    /** Pending chain; {@code remaining} is relative to {@link #chainReceivedAt()}. */
    public static Optional<SpellNetwork.ChainView> chainFor(ResourceLocation id) {
        return Optional.ofNullable(companion != null && companion.id().equals(id) ? companion : chain);
    }

    public static Optional<SpellNetwork.ChainView> chain() { return Optional.ofNullable(chain); }

    /** Read-only client mirror used by HUD and other presentation code. */
    public static int currentForm(ResourceLocation spell) { return SPELL_FORMS.getOrDefault(spell, 0); }
    public static int currentForm(Spell spell) {
        ResourceLocation id = spell.id();
        return id == null ? 0 : com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellForms.clamp(spell, currentForm(id));
    }
    public static SpellForm currentFormDefinition(Spell spell) {
        return com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellForms.at(spell, currentForm(spell));
    }

    /** Stable form id exposed to HUD and other client presentation code. */
    public static ResourceLocation currentFormId(Spell spell) {
        return currentFormDefinition(spell).id();
    }

    /** Number of authored forms exposed to HUD controls. */
    public static int formCount(Spell spell) {
        return com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellForms.normalize(spell.forms()).size();
    }

    /** Translation key for the current form label; HUDs should use this instead of rebuilding keys. */
    public static String currentFormTranslationKey(Spell spell) {
        return currentFormDefinition(spell).translationKey();
    }

    public static long chainReceivedAt() { return chainReceived; }

    /**
     * Client tick: spell cooldowns that ran out are removed and flagged ready. Plays one quiet chime per tick when a
     * spell equipped in the spell bar became ready.
     */
    public static void tickCooldowns(List<ResourceLocation> equipped) {
        long now = gameTime();
        SPELL_COOLDOWNS.entrySet().removeIf(entry -> {
            if (entry.getValue().remainingAt(now) > 0) return false;
            markReady(entry.getKey(), now);
            return true;
        });
        READY.values().removeIf(at -> now - at > READY_FLASH_TICKS || now < at);
        if (READY_PENDING.isEmpty()) return;
        boolean chime = READY_PENDING.stream().anyMatch(equipped::contains);
        READY_PENDING.clear();
        if (chime) {
            readySounds++;
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.6f, 0.35f));
        }
    }

    private static void markReady(ResourceLocation id, long now) {
        READY.put(id, now);
        READY_PENDING.add(id);
    }

    /** Ready flash strength 0..1: two pulses over {@link #READY_FLASH_TICKS} after the cooldown ran out. */
    public static float readyFlash(ResourceLocation spell, long gameTime, float partialTick) {
        Long at = READY.get(spell);
        if (at == null) return 0;
        float t = gameTime - at + partialTick;
        if (t < 0 || t >= READY_FLASH_TICKS) return 0;
        float s = (float) Math.sin(Math.PI * t / (READY_FLASH_TICKS / 2f));
        return s * s;
    }

    /** For tests: chimes played since start. */
    public static int readySounds() { return readySounds; }

    /** Drops state of entities that left the client level and everything on disconnect. */
    public static void prune() {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            MARKERS.clear();
            FLASHES.clear();
            SPELL_COOLDOWNS.clear();
            CHAIN_COOLDOWNS.clear();
            CHARGES.clear();
            SPELL_FORMS.clear();
            READY.clear();
            READY_PENDING.clear();
            chain = companion = null;
            SpellChainHud.clear();
            return;
        }
        long now = level.getGameTime();
        FLASHES.removeIf(flash -> now - flash.received() > FLASH_TICKS || now < flash.received());
        MARKERS.values().removeIf(marker -> {
            Entity entity = level.getEntity(marker.entityId());
            return entity == null || !entity.isAlive();
        });
    }

    private static long gameTime() {
        var level = Minecraft.getInstance().level;
        return level == null ? 0 : level.getGameTime();
    }
}
