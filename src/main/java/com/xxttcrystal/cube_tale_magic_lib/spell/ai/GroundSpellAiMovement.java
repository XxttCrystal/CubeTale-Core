package com.xxttcrystal.cube_tale_magic_lib.spell.ai;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiMovementController;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class GroundSpellAiMovement implements SpellAiMovementController {
    private final Mob mob;
    private long nextPath;
    private long nextTurn;
    private int side = 1;
    private Mode mode = Mode.HOLD;
    private Path ownedPath;
    private int lastNode;
    private boolean strafeOwned;
    private boolean blocked;
    private double bestDistance;
    private long stalledSince;

    public GroundSpellAiMovement(Mob mob) { this.mob = mob; }

    public Result apply(Order order) {
        if (order.mode() == Mode.HOLD) { stop(); return Result.HOLDING; }
        if (!(mob.getNavigation() instanceof GroundPathNavigation) || mob.isPassenger() || mob.isInWaterOrBubble()) {
            stop(); return Result.BLOCKED;
        }
        var heading = order.target().position().subtract(mob.position()).multiply(1, 0, 1);
        if (heading.horizontalDistanceSqr() < 1e-6) heading = mob.getViewVector(1).multiply(1, 0, 1);
        if (heading.horizontalDistanceSqr() < 1e-6) heading = new Vec3(0, 0, 1);
        heading = heading.normalize();
        var tangent = new Vec3(-heading.z, 0, heading.x);
        var intent = order.mode();
        long now = mob.level().getGameTime();
        if (intent != mode) { stop(); mode = intent; blocked = false; }
        if (intent == Mode.STRAFE || intent == Mode.RETREAT) {
            if (now >= nextTurn) {
                if (mob.getRandom().nextFloat() < 0.30F) side = -side;
                nextTurn = now + 20;
            }
            var movement = intent == Mode.RETREAT ? heading.scale(-1).add(tangent.scale(0.35 * side)) : tangent.scale(side);
            if (walkableStep(movement)) return strafe(movement, order.speed());
            var alternate = intent == Mode.RETREAT ? heading.scale(-1).add(tangent.scale(-0.35 * side)) : movement.scale(-1);
            if (walkableStep(alternate)) { side = -side; return strafe(alternate, order.speed()); }
            if (intent == Mode.STRAFE) { stop(); return Result.HOLDING; }
        }
        clearStrafe();
        if (hasPath()) {
            var node = ownedPath.getNextNode();
            double distance = mob.position().distanceToSqr(Vec3.atBottomCenterOf(node.asBlockPos()));
            if (ownedPath.getNextNodeIndex() != lastNode || distance + 0.0625 < bestDistance) {
                lastNode = ownedPath.getNextNodeIndex();
                bestDistance = distance;
                stalledSince = now;
            }
            if (now - stalledSince >= 30) { stopPath(); nextPath = now + 10; blocked = true; }
        }
        if (now < nextPath) return blocked ? Result.BLOCKED : Result.MOVING;
        nextPath = now + 5;
        if (hasPath() && intent != Mode.APPROACH) return Result.MOVING;
        if (intent == Mode.APPROACH && hasPath()
                && mob.getNavigation().getPath().getTarget().distSqr(order.target().blockPosition()) <= 1) return Result.MOVING;
        if (intent == Mode.FIND_SIGHT || intent == Mode.RETREAT) {
            for (double radius : new double[] {2, 4}) for (int direction : new int[] {side, -side}) {
                var delta = tangent.scale(radius * direction).add(heading.scale(intent == Mode.RETREAT ? -radius : radius * 0.5));
                var candidate = SpellAiPositions.safe(mob, mob.position().add(delta));
                if (candidate.isPresent() && (intent != Mode.FIND_SIGHT || visibleFrom(candidate.get(), order.target().getEyePosition()))
                        && moveTo(candidate.get(), order.speed(), now)) return Result.MOVING;
            }
        }
        if (intent != Mode.RETREAT && mob.level().hasChunkAt(order.target().blockPosition())
                && mob.level().getWorldBorder().isWithinBounds(order.target().blockPosition())) {
            var path = mob.getNavigation().createPath(order.target(), 0);
            if (path != null && (path.canReach() || path.getNodeCount() > 1) && mob.getNavigation().moveTo(path, order.speed())) {
                rememberPath(now);
                return Result.MOVING;
            }
        }
        stopPath();
        nextPath = now + 10;
        blocked = true;
        return Result.BLOCKED;
    }

    private boolean walkableStep(Vec3 direction) {
        for (double step : new double[] {0.25, 0.5, 0.85}) {
            Vec3 point = mob.position().add(direction.normalize().scale(step));
            if (!SpellAiPositions.safe(mob, point).filter(safe -> Math.abs(safe.y - point.y) < 0.01).isPresent()) return false;
        }
        return true;
    }
    private Result strafe(Vec3 movement, double speed) {
        stopPath();
        double yaw = Math.toRadians(mob.getYRot());
        var direction = movement.normalize().scale(Math.min(speed, 1));
        mob.getMoveControl().strafe((float)(direction.z * Math.cos(yaw) - direction.x * Math.sin(yaw)),
                (float)(direction.x * Math.cos(yaw) + direction.z * Math.sin(yaw)));
        strafeOwned = true;
        return Result.MOVING;
    }
    private boolean visibleFrom(Vec3 feet, Vec3 target) {
        return mob.level().clip(new ClipContext(feet.add(0, mob.getEyeHeight(), 0), target, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, mob)).getType() == HitResult.Type.MISS;
    }
    private boolean moveTo(Vec3 point, double speed, long now) {
        var path = mob.getNavigation().createPath(BlockPos.containing(point), 0);
        if (path == null || !path.canReach() || !mob.getNavigation().moveTo(path, speed)) return false;
        rememberPath(now);
        return true;
    }
    private void rememberPath(long now) {
        ownedPath = mob.getNavigation().getPath();
        lastNode = -1;
        bestDistance = Double.POSITIVE_INFINITY;
        stalledSince = now;
        blocked = false;
    }
    private boolean hasPath() { return ownedPath != null && mob.getNavigation().getPath() == ownedPath && !ownedPath.isDone(); }
    private void stopPath() {
        if (ownedPath != null && mob.getNavigation().getPath() == ownedPath) mob.getNavigation().stop();
        ownedPath = null;
    }
    private void clearStrafe() {
        if (!strafeOwned) return;
        mob.getMoveControl().strafe(0, 0);
        mob.setXxa(0);
        mob.setZza(0);
        strafeOwned = false;
    }
    public void stop() {
        stopPath();
        clearStrafe();
        mode = Mode.HOLD;
    }
}
