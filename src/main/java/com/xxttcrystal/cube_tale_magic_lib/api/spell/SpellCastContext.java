package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import java.util.Objects;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Mutable state of one cast, owned by the server. */
public final class SpellCastContext {
    private final LivingEntity caster;
    private final Holder<Spell> spell;
    private final CastSource source;
    private final int castId;
    private final Vec3 startPosition;
    private final long startTick;
    @Nullable
    private final ChainLink chain;
    private final CompoundTag data;
    private SpellTarget target = SpellTarget.NONE;
    private double progress;
    private double speed = 1;
    private int resolveCount;
    private double nextResolveAt;
    private boolean ended;
    private boolean finishChain;
    private double chantLength;
    /** Channel duration saved separately from the current phase's opening chant length. */
    private double channelLength;
    private boolean channelWarmup;
    private boolean channeling;
    private int level = 1;
    /** Form selected for this cast; fixed when the pipeline starts it. */
    private int formIndex;
    private UUID sessionId = UUID.randomUUID();
    @Nullable private Vec3 fixedAimPoint;
    @Nullable private Float fixedAimYaw;
    private boolean consumesMana;
    private double extraManaSpent;
    public double extraManaSpent() { return extraManaSpent; }
    public void pipelineSetExtraManaSpent(double amount) { extraManaSpent = amount; }

    /** Position of this cast inside a chain. {@code data} is shared by every segment of the chain. */
    public record ChainLink(Holder<SpellChain> chain, int node, int segment) {}

    public SpellCastContext(LivingEntity caster, Holder<Spell> spell, CastSource source, int castId,
                            @Nullable ChainLink chain, @Nullable CompoundTag chainData) {
        this.caster = Objects.requireNonNull(caster, "caster");
        this.spell = Objects.requireNonNull(spell, "spell");
        this.source = Objects.requireNonNull(source, "source");
        this.castId = castId;
        this.chain = chain;
        this.data = chainData != null ? chainData : new CompoundTag();
        this.startPosition = caster.position();
        this.startTick = caster.level().getGameTime();
    }

    public LivingEntity caster() { return caster; }
    public ServerLevel level() { return (ServerLevel) caster.level(); }
    public Holder<Spell> spellHolder() { return spell; }
    public Spell spell() { return spell.value(); }
    public SpellProperties properties() { return spell.value().properties(); }
    public CastSource source() { return source; }
    public int castId() { return castId; }
    public UUID sessionId() { return sessionId; }
    public boolean consumesMana() { return consumesMana; }
    public boolean hasFixedAim() { return fixedAimPoint != null; }
    @Nullable public Vec3 fixedAimPoint() { return fixedAimPoint; }

    /** Fixed world-space aim for AI requests; normal player casts retain live look-ray aiming. */
    public Vec3 aimPoint(double fallbackRange) {
        return fixedAimPoint != null ? fixedAimPoint : TargetSelector.aimPoint(caster, fallbackRange, TargetingSpec.LIVING_OTHERS);
    }

    public Vec3 aimDirection() {
        if (fixedAimPoint == null) return caster.getViewVector(1);
        Vec3 direction = fixedAimPoint.subtract(caster.getEyePosition());
        return direction.lengthSqr() > 1e-12 ? direction.normalize() : caster.getViewVector(1);
    }

    public float aimYaw() { return fixedAimYaw != null ? fixedAimYaw : caster.getYHeadRot(); }
    public Vec3 startPosition() { return startPosition; }
    public long startTick() { return startTick; }
    @Nullable public ChainLink chain() { return chain; }
    /** Free per-cast storage; shared and persisted across the segments of a chain. */
    public CompoundTag data() { return data; }

    /** On successful completion count this segment and end the chain instead of advancing to its next node. */
    public void finishChainOnCompletion() { finishChain = true; }
    public boolean finishesChain() { return finishChain; }

    public SpellTarget target() { return target; }
    public void setTarget(SpellTarget target) { this.target = Objects.requireNonNull(target, "target"); }

    /** Resolved locked entity, or {@code null}. */
    @Nullable
    public Entity targetEntity() {
        return target instanceof SpellTarget.EntityTarget entity ? entity.resolve(caster.level()) : null;
    }

    /** Elapsed ticks in the current phase; a channel with an opening warmup advances in real game ticks. */
    public double progress() { return progress; }
    /** Chant ticks advanced per game tick. */
    public double speed() { return speed; }
    public int resolveCount() { return resolveCount; }

    /**
     * Effective length of the current phase. It is the opening warmup while {@link #channelWarmup()} is true and the
     * channel duration afterwards. Legacy continuous casts expose their original duration here.
     */
    public double chantLength() { return chantLength; }

    /** True while a continuous cast is in its optional opening warmup. */
    public boolean channelWarmup() { return channelWarmup; }

    /** True once a continuous cast has entered its repeated-resolve phase. */
    public boolean channeling() { return channeling; }

    /** Charge ratio 0..1 against {@link #chantLength()}; 1 for instant spells, zero-length chants and unlimited channels. */
    public double charge() {
        return chantLength <= 0 ? 1 : Math.min(1, progress / chantLength);
    }

    /** The caster's {@code spell_power} (1 = 100%). Element scaling is chosen explicitly by each spell. */
    public double power() { return ModAttributes.value(caster, "spell_power"); }

    /** The caster's {@code <element>_power} for an element path such as {@code fire}; 1 when not defined. */
    public double elementPower(String elementPath) {
        String path = elementPath + "_power";
        return ModAttributes.all().containsKey(path) ? ModAttributes.value(caster, path) : 1;
    }

    /** The caster's level of this spell, fixed when the cast starts (players: stored level; others: lowest level). */
    public int spellLevel() { return level; }
    public int formIndex() { return formIndex; }
    public SpellForm form() { return SpellForms.at(spell.value(), formIndex); }

    public boolean ended() { return ended; }

    // Pipeline-internal mutators; spells read the values above.
    public void pipelineAdvance(double speed) { this.speed = speed; this.progress += speed; }
    public void pipelineSetSpeed(double speed) { this.speed = speed; }
    public void pipelineSetChantLength(double length) { this.chantLength = length; }
    public void pipelineSetChannelLength(double length) { this.channelLength = length; }
    public void pipelineSetChannelWarmup(boolean value) {
        channelWarmup = value;
        channeling = !value;
    }
    public void pipelineSetChanneling(boolean value) {
        channelWarmup = false;
        channeling = value;
    }
    /** Switches a two-phase continuous cast to its fixed-tick channel and starts its first resolve immediately. */
    public void pipelineEnterChannel() {
        channelWarmup = false;
        channeling = true;
        progress = 0;
        speed = 1;
        chantLength = channelLength;
        nextResolveAt = 0;
    }
    public void pipelineSetLevel(int level) { this.level = level; }
    public void pipelineSetForm(int index) { this.formIndex = SpellForms.clamp(spell.value(), index); }
    public void pipelineSetSession(UUID value) { sessionId = Objects.requireNonNull(value); }
    public void pipelineSetConsumesMana(boolean value) { consumesMana = value; }
    public void pipelineSetAim(Vec3 point, @Nullable Float yaw) {
        fixedAimPoint = Objects.requireNonNull(point);
        Vec3 direction = point.subtract(caster.getEyePosition());
        fixedAimYaw = yaw != null ? yaw : direction.horizontalDistanceSqr() > 1e-12
                ? (float) Math.toDegrees(Math.atan2(-direction.x, direction.z)) : caster.getYHeadRot();
    }
    public void pipelineResolved() { resolveCount++; }
    public double pipelineNextResolveAt() { return nextResolveAt; }
    public void pipelineSetNextResolveAt(double value) { nextResolveAt = value; }
    public void pipelineEnd() { ended = true; }
}
