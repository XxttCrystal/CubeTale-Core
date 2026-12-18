#version 150

// x: blade root 0 -> true tip 1. y: head age 0 -> expired tail 1.
in vec4 vertexColor;
in vec2 profile;
out vec4 fragColor;
uniform float GameTime;

vec2 flameTexel(vec2 coordinates) {
    vec2 grid = coordinates * vec2(12.0, 14.0);
    vec2 footprint = max(fwidth(grid), vec2(0.001));
    vec2 cell = floor(grid) + 0.5;
    vec2 offset = fract(grid) - 0.5;
    vec2 edge = smoothstep(0.5 - min(footprint, 0.5), vec2(0.5), abs(offset));
    cell += sign(offset) * 0.5 * edge;
    return mix(cell, grid, smoothstep(0.5, 1.0, footprint)) / vec2(12.0, 14.0);
}

void main() {
    if (profile.x > 3.5) {
        vec2 texel = flameTexel(vec2(profile.y, profile.x - 4.0));
        float height = texel.y;
        float clock = GameTime * 1200.0;
        float travel = texel.x * 4.0 - clock * 4.6;
        float bend = travel - 2.8 * height + 0.85 * sin(travel * 0.49 + height * 5.0 - clock * 2.1);
        float plume = 0.5 + 0.5 * sin(bend + 0.66 * sin(bend * 1.61 - clock * 1.7));
        float reach = 0.19 + 0.70 * plume * plume + 0.08 * sin(bend * 2.36 - clock * 2.4);
        float density = reach - height;
        if (density < -0.12) discard;
        float coverage = smoothstep(-0.035, 0.065, density);
        float glow = smoothstep(-0.12, 0.015, density);
        float heat = smoothstep(0.0, 0.56, density);
        vec3 fire = mix(vertexColor.rgb * 0.64, vertexColor.rgb, heat);
        float streak = 0.5 + 0.5 * cos(2.0 * bend - 9.0 * height - clock * 3.5);
        float filament = smoothstep(0.42, 0.82, plume) * smoothstep(0.015, 0.16, height) * heat;
        fire = mix(fire, mix(vertexColor.rgb, vec3(1.0, 0.78, 1.0), 0.69), filament * (0.48 + 0.52 * streak));
        fragColor = vec4(fire, vertexColor.a * (0.18 * glow + coverage * (0.57 + 0.25 * heat)));
        return;
    }
    bool flaming = profile.x >= 1.5;
    float across = clamp(profile.x - (flaming ? 2.0 : 0.0), 0.0, 1.0);
    float age = clamp(profile.y, 0.0, 1.0);
    float rimDistance = abs(across - 0.94);
    float core = 1.0 - smoothstep(0.008, 0.032, rimDistance);
    float halo = exp(-rimDistance * 9.0);
    float face = smoothstep(0.0, 0.22, across) * 0.52;
    float tipFade = 1.0 - smoothstep(0.98, 1.0, across);
    float fade = pow(1.0 - age, 1.15);
    float alpha = vertexColor.a * (face + halo * 0.50 + core * 0.8) * tipFade * fade;
    vec3 colour = mix(vertexColor.rgb, vec3(1.0, 0.985, 0.94), core * 0.93);
    if (flaming) {
        float phase = GameTime * 1200.0 * 7.0;
        float curl = age * 42.0 + 2.2 * across + sin(age * 15.0 - phase);
        float tongue = pow(0.5 + 0.5 * sin(curl + phase), 2.0);
        float flameBase = 0.48 - 0.42 * tongue;
        float flame = smoothstep(flameBase, flameBase + 0.12, across);
        float ridge = smoothstep(0.80, 0.90, across);
        alpha = vertexColor.a * (0.98 * flame + 0.30 * ridge) * tipFade * pow(1.0 - age, 0.62);
        colour = vertexColor.rgb * vec3(1.18, 0.52, 1.45) + vec3(0.16, 0.06, 0.14) * ridge;
        float glint = pow(0.5 + 0.5 * cos(age * 13.0 - phase * 1.75), 5.0);
        colour = mix(colour, vec3(0.98, 0.64, 1.0), ridge * glint * 0.77);
    }
    if (alpha < 0.003) discard;
    fragColor = vec4(colour, alpha);
}
