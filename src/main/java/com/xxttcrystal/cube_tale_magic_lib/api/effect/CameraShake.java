package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import java.util.List;

public record CameraShake(double frequencyHz, float yawDegrees, float pitchDegrees, float rollDegrees,
                          List<Key> envelope) {
    public record Key(int tick, float strength) {
        public Key {
            if (tick < 0 || !Float.isFinite(strength) || strength < 0 || strength > 1)
                throw new IllegalArgumentException("Shake key requires a nonnegative tick and strength 0..1");
        }
    }

    public record Offset(float yaw, float pitch, float roll) {
        public static final Offset ZERO = new Offset(0, 0, 0);
    }

    public CameraShake {
        envelope = List.copyOf(envelope);
        if (!Double.isFinite(frequencyHz) || frequencyHz <= 0 || !amplitude(yawDegrees)
                || !amplitude(pitchDegrees) || !amplitude(rollDegrees) || envelope.size() < 2
                || envelope.getFirst().tick() != 0 || envelope.getLast().strength() != 0)
            throw new IllegalArgumentException("Shake requires finite amplitudes, positive frequency and a finite envelope ending at zero");
        for (int index = 1; index < envelope.size(); index++) {
            if (envelope.get(index).tick() <= envelope.get(index - 1).tick())
                throw new IllegalArgumentException("Shake key times must increase");
        }
    }

    private static boolean amplitude(float degrees) { return Float.isFinite(degrees) && degrees >= 0; }

    public Offset sample(double ageTicks, int seed, double screenScale) {
        if (!Double.isFinite(ageTicks) || ageTicks < 0 || ageTicks >= envelope.getLast().tick()
                || !Double.isFinite(screenScale) || screenScale <= 0) return Offset.ZERO;
        int index = 1;
        while (ageTicks > envelope.get(index).tick()) index++;
        Key from = envelope.get(index - 1), to = envelope.get(index);
        double along = (ageTicks - from.tick()) / (to.tick() - from.tick());
        double strength = (from.strength() + (to.strength() - from.strength()) * along * along * (3 - 2 * along))
                * Math.min(1, screenScale);
        double time = ageTicks * frequencyHz * Math.PI / 10;
        double phase = (seed & 0xffff) * (Math.PI / 32768);
        return new Offset((float) (strength * yawDegrees * Math.sin(time + phase)),
                (float) (strength * pitchDegrees * Math.cos(time * 1.17 + phase)),
                (float) (strength * rollDegrees * Math.sin(time * 0.81 - phase)));
    }
}
