package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.Objects;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;

/** Shared ally selection and spell friendly-fire rules. Self damage keeps the spell's own policy. */
public final class SpellRelations {
    private SpellRelations() {}

    /** Alliances are symmetric here, including an owner and its pets even without scoreboard teams. */
    public static boolean isAlly(Entity first, Entity second) {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(second, "second");
        PlayerTeam firstTeam = team(first);
        return first == second || first.isAlliedTo(second) || second.isAlliedTo(first)
                || firstTeam != null && firstTeam.isAlliedTo(team(second))
                || principal(first).equals(principal(second));
    }

    /** Uses live alliances when available, otherwise the saved identity and current scoreboard memberships. */
    public static boolean isAlly(DamageOrigin origin, @Nullable Entity caster, Entity target) {
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(target, "target");
        if (caster != null) return isAlly(caster, target);
        UUID sourcePrincipal = origin.owner() == null ? origin.caster() : origin.owner();
        PlayerTeam sourceTeam = origin.team(target);
        return origin.caster().equals(target.getUUID()) || sourcePrincipal.equals(principal(target))
                || sourceTeam != null && sourceTeam.isAlliedTo(team(target));
    }

    /** Whether a spell may damage this entity; does not replace the target's normal hurt checks. */
    public static boolean canDamage(@Nullable Entity caster, Entity target) {
        Objects.requireNonNull(target, "target");
        return caster == null || canDamage(DamageOrigin.capture(caster), caster, target);
    }

    /** Uses live relations when available, otherwise the projectile's persisted attribution. */
    public static boolean canDamage(DamageOrigin origin, @Nullable Entity caster, Entity target) {
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(target, "target");
        if (origin.caster().equals(target.getUUID())) return true;
        MinecraftServer server = target.getServer();
        if (origin.playerControlled() && target instanceof Player player) {
            if (server != null && !server.isPvpAllowed()) return false;
            Entity controller = caster instanceof Player ? caster : playerOwner(caster);
            if (controller instanceof Player owner && !player.canHarmPlayer(owner)) return false;
        }
        PlayerTeam sourceTeam = caster == null ? origin.team(target) : team(caster);
        // A tamed animal inherits its owner's team, including when the owner is in another dimension/offline.
        if (origin.inheritsOwnerTeam() && origin.ownerScoreboardName() != null && server != null)
            sourceTeam = target.level().getScoreboard().getPlayersTeam(origin.ownerScoreboardName());
        PlayerTeam targetTeam = team(target);
        // Explicit team friendly fire takes precedence over the fallback pet/ally protection.
        if (sourceTeam != null && sourceTeam.isAlliedTo(targetTeam)) return sourceTeam.isAllowFriendlyFire();
        UUID sourcePrincipal = origin.owner() == null ? origin.caster() : origin.owner();
        if (sourcePrincipal.equals(principal(target))) return false;
        return caster == null || !isAlly(caster, target);
    }

    @Nullable
    private static PlayerTeam team(Entity entity) {
        if (entity instanceof TamableAnimal animal && animal.isTame()) {
            String ownerName = scoreboardName(entity.getServer(), ownerUuid(entity));
            if (ownerName != null) return entity.level().getScoreboard().getPlayersTeam(ownerName);
        }
        return entity.getTeam();
    }

    private static UUID principal(Entity entity) {
        UUID owner = ownerUuid(entity);
        return owner == null ? entity.getUUID() : owner;
    }

    @Nullable
    private static UUID ownerUuid(@Nullable Entity entity) {
        return entity instanceof OwnableEntity ownable ? ownable.getOwnerUUID() : null;
    }

    @Nullable
    private static Entity playerOwner(@Nullable Entity entity) {
        UUID owner = ownerUuid(entity);
        MinecraftServer server = entity == null ? null : entity.getServer();
        return owner == null || server == null ? null : server.getPlayerList().getPlayer(owner);
    }

    @Nullable
    private static String scoreboardName(@Nullable MinecraftServer server, @Nullable UUID player) {
        if (server == null || player == null) return null;
        var online = server.getPlayerList().getPlayer(player);
        if (online != null) return online.getScoreboardName();
        var cache = server.getProfileCache();
        return cache == null ? null : cache.get(player).map(profile -> profile.getName()).orElse(null);
    }

    /** Identity, not a frozen team: impact always looks up the current scoreboard and friendly-fire setting. */
    public record DamageOrigin(UUID caster, String scoreboardName, @Nullable UUID owner,
                               @Nullable String ownerScoreboardName, boolean playerControlled,
                               boolean inheritsOwnerTeam) {
        public DamageOrigin {
            Objects.requireNonNull(caster, "caster");
            Objects.requireNonNull(scoreboardName, "scoreboardName");
        }

        public static DamageOrigin capture(Entity entity) {
            UUID owner = ownerUuid(entity);
            String ownerName = SpellRelations.scoreboardName(entity.getServer(), owner);
            return new DamageOrigin(entity.getUUID(), entity.getScoreboardName(), owner, ownerName,
                    entity instanceof Player || ownerName != null,
                    entity instanceof TamableAnimal animal && animal.isTame());
        }

        @Nullable
        private PlayerTeam team(Entity target) {
            String name = inheritsOwnerTeam && ownerScoreboardName != null ? ownerScoreboardName : scoreboardName;
            return target.level().getScoreboard().getPlayersTeam(name);
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Caster", caster);
            tag.putString("ScoreboardName", scoreboardName);
            if (owner != null) tag.putUUID("Owner", owner);
            if (ownerScoreboardName != null) tag.putString("OwnerScoreboardName", ownerScoreboardName);
            tag.putBoolean("PlayerControlled", playerControlled);
            tag.putBoolean("InheritsOwnerTeam", inheritsOwnerTeam);
            return tag;
        }

        @Nullable
        public static DamageOrigin load(CompoundTag tag) {
            if (!tag.hasUUID("Caster") || !tag.contains("ScoreboardName")) return null;
            return new DamageOrigin(tag.getUUID("Caster"), tag.getString("ScoreboardName"),
                    tag.hasUUID("Owner") ? tag.getUUID("Owner") : null,
                    tag.contains("OwnerScoreboardName") ? tag.getString("OwnerScoreboardName") : null,
                    tag.getBoolean("PlayerControlled"), tag.getBoolean("InheritsOwnerTeam"));
        }
    }
}
