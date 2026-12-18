package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.List;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Focused continuous-body-sweep checks; no client, world or integration run is needed. */
public final class SpellMovementGeometryCheck {
    private static int checks;
    private static final AABB BODY = new AABB(-0.3, 0, -0.3, 0.3, 1.8, 0.3);

    private SpellMovementGeometryCheck() {}

    public static void main(String[] args) {
        Vec3 east = new Vec3(1, 0, 0);
        close(SpellMovement.firstHit(BODY, east, 19, new AABB(5, -1, -2, 6, 4, 2)), 4.7, "Full body stops before a wall");
        close(SpellMovement.firstHit(BODY, east, 19, new AABB(5, 0, -2, 5.001, 4, 2)), 4.7, "Thin walls cannot be skipped");
        close(SpellMovement.firstHit(BODY, east, 19, new AABB(4, 1.7, -1, 5, 3, 1)), 3.7, "Eye-ray clearance cannot hide head obstruction");
        close(SpellMovement.firstHit(BODY, east, 19, new AABB(4, -0.1, -1, 5, 0.2, 1)), 3.7, "Low obstacles stop the feet");
        close(SpellMovement.firstHit(BODY, east, 19, new AABB(-20, -1, -20, 20, 0, 20)), 19, "Ground contact permits horizontal movement");
        close(SpellMovement.firstHit(BODY, east, 19, new AABB(4, 1.8, -1, 5, 3, 1)), 19, "Touching a parallel ceiling stays clear");
        close(SpellMovement.firstHit(BODY, east, 19, new AABB(4, 0, 0.300001, 5, 4, 1)), 19, "Near miss beside body is clear");
        close(SpellMovement.firstHit(BODY, east, 19, new AABB(-2, 0, -1, -0.3, 2, 1)), 19, "Moving away from wall contact stays clear");
        close(SpellMovement.firstHit(BODY, east, 19, new AABB(0.3, 0, -1, 1, 2, 1)), 0, "Moving inward from wall contact is blocked");
        close(SpellMovement.firstHit(BODY, east, 19, new AABB(-0.1, 0, -1, 1, 2, 1)), 0, "An overlapping body cannot tunnel out through the block");
        Vec3 diagonal = new Vec3(1, 0, 1).normalize();
        close(SpellMovement.firstHit(BODY, diagonal, 19, new AABB(5, 0, 5, 6, 4, 6)), 4.7 * Math.sqrt(2), "Diagonal sweep stops on original line");
        close(SpellMovement.firstHit(BODY, diagonal, 19, new AABB(5, 0, 0, 6, 4, 1)), 19, "Broadphase-only corner obstacle does not block the line");
        close(SpellMovement.firstHit(BODY, new Vec3(0, 1, 0), 19, new AABB(-1, 4, -1, 1, 5, 1)), 2.2, "Upward sweep includes body height");
        close(SpellMovement.firstHit(BODY, new Vec3(0, -1, 0), 19, new AABB(-1, -5, -1, 1, -4, 1)), 4, "Downward sweep stops feet at ground");
        for (int sign : new int[] {-1, 1}) {
            Vec3 direction = new Vec3(sign, 0, 0);
            AABB obstacle = sign > 0 ? new AABB(16, -64, -16, 32, 320, 16)
                    : new AABB(-32, -64, -16, -16, 320, 16);
            close(SpellMovement.firstHit(BODY, direction, 19, obstacle), 15.7, "Missing full chunk stops entire body on either side");
        }
        AABB bounds = new AABB(-10, -64, -10, 10, 320, 10);
        close(SpellMovement.limitToBounds(BODY, east, 19, bounds), 9.7, "World border includes body width");
        close(SpellMovement.limitToBounds(BODY, new Vec3(0, 1, 0), 1000, bounds), 318.2, "Build ceiling includes full height");
        close(SpellMovement.limitToBounds(BODY, new Vec3(0, -1, 0), 1000, bounds), 64, "Build floor constrains feet");
        close(SpellMovement.limitToBounds(BODY.move(20, 0, 0), east, 19, bounds), 0, "Body outside valid world bounds cannot advance");
        close(SpellMovement.limitToBounds(BODY, diagonal, 19, bounds), 9.7 * Math.sqrt(2), "Diagonal boundary clipping keeps original direction");
        close(SpellMovement.limitToBounds(BODY, east, 2, bounds), 2, "Unobstructed shorter requests are preserved");
        SpellMovement.Path path = new SpellMovement.Path(Vec3.ZERO, new Vec3(3, 4, 0), true);
        close(path.distance(), 5, "Path reports actual distance");
        if (!path.blocked()) throw new AssertionError("Path preserves blocked state");
        checks++;
        require(SpellArea.intersectsSweep(BODY, new Vec3(10, 0, 0), new AABB(4, 0, -0.2, 5, 2, 0.2)),
                "The damage sweep includes enemies between the endpoints");
        require(SpellArea.intersectsSweep(BODY, new Vec3(10, 0, 0), new AABB(4, 0, 0.25, 5, 2, 0.6)),
                "The damage sweep includes the body width");
        require(!SpellArea.intersectsSweep(BODY, new Vec3(10, 0, 0), new AABB(4, 0, 0.31, 5, 2, 0.6)),
                "Targets outside the body corridor are excluded");
        require(!SpellArea.intersectsSweep(BODY, new Vec3(10, 0, 10), new AABB(4, 0, -0.3, 5, 2, 0.3)),
                "The damage sweep excludes diagonal broadphase-only targets");
        require(SpellArea.intersectsSweep(BODY, new Vec3(10, 0, 10), new AABB(4, 0, 4, 5, 2, 5)),
                "The diagonal damage sweep includes actual crossed targets");
        require(SpellArea.intersectsSweep(BODY, new Vec3(0, 8, 0), new AABB(-0.2, 5, -0.2, 0.2, 6, 0.2)),
                "The damage sweep supports upward travel");
        require(!SpellArea.intersectsSweep(BODY, new Vec3(10, 0, 0), new AABB(4, 1.81, -0.2, 5, 3, 0.2)),
                "Targets above the swept body's height are excluded");
        surfaceLanding();
        System.out.println("Spell movement focused geometry: " + checks + " checks passed.");
    }

    private static void surfaceLanding() {
        AABB block = new AABB(5, 0, -0.5, 6, 1, 0.5);
        Vec3 hit = new Vec3(5.5, 1, 0);
        var full = SpellMovement.surfaceCandidates(Vec3.ZERO, BODY, hit, block, List.of(block));
        close(full.getFirst().x, hit.x, "An unobstructed full-block top preserves the aimed X");
        close(full.getFirst().z, hit.z, "An unobstructed full-block top preserves the aimed Z");
        close(full.getFirst().y, 1.0001, "Feet stop just above the actual full-block collision height");
        require(SpellMovement.terminalSupport(BODY, full.getFirst(), block),
                "An upward approach may enter only its selected final support");
        require(!BODY.move(full.getFirst()).intersects(block), "The complete final body clears its selected support");
        Vec3 edge = new Vec3(5.001, 1, 0.499);
        var edgeCandidates = SpellMovement.surfaceCandidates(Vec3.ZERO, BODY, edge, block, List.of(block));
        close(edgeCandidates.getFirst().x, edge.x, "Safe top-edge aiming is not forced to block center");
        close(edgeCandidates.getFirst().z, edge.z, "Safe top-edge aiming preserves its edge coordinate");

        AABB slab = new AABB(5, 0, -0.5, 6, 0.5, 0.5);
        var half = SpellMovement.surfaceCandidates(Vec3.ZERO, BODY, new Vec3(5.5, 0.5, 0), slab, List.of(slab));
        close(half.getFirst().y, 0.5001, "Bottom slabs use their true half-block top");
        require(SpellMovement.terminalSupport(BODY, half.getFirst(), slab), "Bottom slab lips support an upward landing");
        AABB carpet = new AABB(5, 0, -0.5, 6, 0.0625, 0.5);
        var thin = SpellMovement.surfaceCandidates(Vec3.ZERO, BODY, new Vec3(5.5, 0.0625, 0), carpet, List.of(carpet));
        close(thin.getFirst().y, 0.0626, "Thin collision tops retain their actual height");

        AABB higherStair = new AABB(5.5, 0.5, -0.5, 6, 1, 0.5);
        Vec3 lowerHit = new Vec3(5.49, 0.5, 0);
        var stair = SpellMovement.surfaceCandidates(Vec3.ZERO, BODY, lowerHit, slab, List.of(slab, higherStair));
        require(BODY.move(stair.getFirst()).intersects(higherStair),
                "The original aimed lower tread is rejected when the body overlaps a higher stair part");
        Vec3 fitted = stair.stream().filter(point -> !BODY.move(point).intersects(higherStair)).findFirst().orElseThrow();
        close(fitted.x, 5.1999, "The nearest safe tread position accounts for complete body width");
        close(fitted.z, 0, "Stair fitting does not shift the unobstructed horizontal axis");
        close(fitted.y, 0.5001, "Stair fitting does not promote a lower tread onto the higher step");
        require(fitted.distanceTo(lowerHit) < 0.3002, "Stair fitting chooses a nearby edge-clearance point");
        require(SpellMovement.terminalSupport(BODY, fitted, slab), "Fitted lower-tread support is allowed at the end");
        require(!SpellMovement.terminalSupport(BODY, fitted, higherStair),
                "The higher shape in the same stair is never treated as the selected lower support");
        Vec3 approach = full.getFirst().normalize();
        double distance = full.getFirst().length();
        require(SpellMovement.firstHit(BODY, approach, distance, new AABB(3, -1, -1, 3.001, 4, 1)) < distance,
                "An earlier thin wall remains solid on an adjusted top-surface approach");
        AABB head = new AABB(5, 2, -0.5, 6, 3, 0.5);
        require(BODY.move(full.getFirst()).intersects(head), "Low headroom rejects a top-surface destination");
        require(!SpellMovement.terminalSupport(BODY.move(0, 2, 0), new Vec3(5.5, -0.9999, 0), block),
                "Descending approaches cannot exempt collision support");
        require(!SpellMovement.terminalSupport(BODY.move(5.4, 0, 0), new Vec3(0.1, 1.0001, 0), block),
                "A body already embedded in a support cannot tunnel through it");
        require(!SpellMovement.terminalSupport(BODY, new Vec3(5.5, 1.5, 0), block),
                "A passing obstacle beneath a higher destination is not a terminal landing support");
        require(!SpellMovement.terminalSupport(BODY, new Vec3(8, 1.0001, 0), block),
                "An obstacle traversed before a distant endpoint is not a terminal landing support");
        Vec3 far = new Vec3(25_000_000, 100, -25_000_000);
        var distant = SpellMovement.surfaceCandidates(far, BODY.move(far), hit.add(far), block.move(far), List.of(block.move(far)));
        close(distant.getFirst().x - far.x, hit.x, "Top-surface candidate generation preserves far-coordinate X");
        close(distant.getFirst().y - far.y, 1.0001, "Top-surface candidate generation preserves far-coordinate height");
    }

    private static void close(double actual, double expected, String message) {
        if (Math.abs(actual - expected) > 1.0e-6) throw new AssertionError(message + ": " + actual + " != " + expected);
        checks++;
    }

    private static void require(boolean result, String message) {
        if (!result) throw new AssertionError(message);
        checks++;
    }
}
