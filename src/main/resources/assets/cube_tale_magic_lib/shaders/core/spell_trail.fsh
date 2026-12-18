#version 150

// Spell projectile effects. UV0.y selects the primitive:
//   0..1  glow ribbon:  x = across the ribbon (-1..1), y = point age (0 head .. 1 expired)
//   2..3  smoke ribbon: x = across, y - 2 = age
//   4..6  glow orb:     x and y - 5 = position on the billboard (-1..1)
//   7..9  glow face:    x and y - 8 = position on a cube face (-1..1); bright rim, translucent middle
uniform float TrailTime;

in vec4 vertexColor;
in vec2 profile;
out vec4 fragColor;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
}

void main() {
    vec3 color = vertexColor.rgb;
    float alpha;
    if (profile.y < 1.5) {
        float d = abs(profile.x);
        float age = clamp(profile.y, 0.0, 1.0);
        float core = 1.0 - smoothstep(0.18, 0.42, d);
        float halo = exp(-d * 3.2) * (1.0 - smoothstep(0.8, 1.0, d));
        color = mix(color, vec3(1.0), core * (1.0 - age) * 0.75);
        alpha = vertexColor.a * clamp(core * 0.9 + halo * 0.6, 0.0, 1.0) * (1.0 - age);
    } else if (profile.y < 3.5) {
        float age = clamp(profile.y - 2.0, 0.0, 1.0);
        float d = abs(profile.x);
        float wisps = noise(vec2(profile.x * 2.5 + 7.0, age * 9.0 - TrailTime * 1.3))
                * 0.65 + noise(vec2(profile.x * 6.0, age * 21.0 + TrailTime * 0.7)) * 0.35;
        float body = 1.0 - smoothstep(0.35, 1.0, d + (wisps - 0.5) * 0.5);
        float fade = smoothstep(0.0, 0.12, age) * (1.0 - smoothstep(0.55, 1.0, age));
        color *= 0.85 + 0.3 * wisps;
        alpha = vertexColor.a * body * fade * (0.55 + 0.45 * wisps);
    } else if (profile.y > 6.5) {
        vec2 p = vec2(profile.x, profile.y - 8.0);
        float edge = max(abs(p.x), abs(p.y));
        float rim = smoothstep(0.62, 1.0, edge);
        color = mix(color, vec3(1.0), rim * 0.55);
        alpha = vertexColor.a * (0.5 + 0.5 * rim);
    } else {
        vec2 p = vec2(profile.x, profile.y - 5.0);
        float r = length(p);
        float pulse = 0.9 + 0.1 * sin(TrailTime * 9.0);
        float core = 1.0 - smoothstep(0.12, 0.34, r);
        float halo = exp(-r * 4.0) * (1.0 - smoothstep(0.75, 1.0, r));
        color = mix(color, vec3(1.0), core * 0.85);
        alpha = vertexColor.a * clamp(core + halo * 0.85 * pulse, 0.0, 1.0);
    }
    if (alpha < 0.004) discard;
    fragColor = vec4(color, alpha);
}
