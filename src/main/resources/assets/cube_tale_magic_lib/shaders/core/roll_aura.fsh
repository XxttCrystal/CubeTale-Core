#version 150

#moj_import <fog.glsl>

uniform sampler2D Sampler0;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in vec2 skinUV;
in vec3 localPos;
in vec3 viewPosition;
in vec3 viewNormal;
in float vertexDistance;
flat in float phase;
flat in float shell;
flat in float intensity;

out vec4 fragColor;

void main() {
    vec4 skin = texture(Sampler0, skinUV);
    if (skin.a < 0.1) discard;

    // 3D model-space coordinates keep the golden bands continuous across limbs, torso and outer skin layers.
    vec3 p = localPos;
    float swirl = atan(p.z, p.x + 0.0001);
    float warp = sin(p.y * 5.2 + swirl * 2.0 - phase * 9.5) * 0.45
               + cos((p.x - p.z) * 4.8 + phase * 6.5) * 0.25;
    float flow = p.y * 8.5 + (p.x * 2.6 + p.z * 2.1) + warp - phase * 18.0;

    // Primary smooth ribbon + crisp golden filigree thread + subtle drifting glints.
    // Integer swirl multipliers keep the periodic waves completely seamless across the +-pi meridian.
    float primaryWave = 0.5 + 0.5 * sin(flow);
    float ribbon = smoothstep(0.60, 0.94, primaryWave);
    float filigree = pow(clamp(sin(flow * 2.0 + 0.65 + warp * 1.4), 0.0, 1.0), 10.0);
    float secondary = smoothstep(0.74, 0.98, 0.5 + 0.5 * sin(flow * 0.55 - swirl * 2.0 - phase * 11.0));
    float sparks = pow(clamp(sin(flow * 3.1 + p.x * 9.0) * sin(p.y * 13.0 - p.z * 8.0 - phase * 14.0), 0.0, 1.0), 14.0);

    float nLen = length(viewNormal);
    float vLen = length(viewPosition);
    vec3 n = nLen > 0.0001 ? (viewNormal / nLen) : vec3(0.0, 0.0, 1.0);
    vec3 v = vLen > 0.0001 ? (-viewPosition / vLen) : vec3(0.0, 0.0, 1.0);
    float fresnel = 1.0 - abs(dot(n, v));
    float rim = pow(clamp(fresnel, 0.0, 1.0), 2.4);

    // Quick startup shimmer, clean sustain across the invulnerability window, smooth dissolve at the end.
    float fadeIn = smoothstep(0.0, 0.08, phase);
    float fadeOut = 1.0 - smoothstep(0.58, 1.0, phase);
    float envelope = mix(0.85, 1.0, fadeIn) * fadeOut;
    float flash = exp(-10.0 * phase);

    float heat = clamp(0.46 * ribbon + 0.48 * filigree + 0.20 * secondary + 0.42 * rim + 0.26 * flash + 0.45 * sparks, 0.0, 1.0);
    vec3 deepGold = vec3(0.86, 0.48, 0.08);
    vec3 brightGold = vec3(1.00, 0.79, 0.25);
    vec3 whiteGold = vec3(1.00, 0.97, 0.80);
    vec3 gold = mix(deepGold, brightGold, smoothstep(0.08, 0.62, heat));
    gold = mix(gold, whiteGold, smoothstep(0.62, 0.98, heat));

    // Preserve subtle skin luminance variation on the inner layer without muddying the gold.
    float skinLuma = dot(skin.rgb, vec3(0.299, 0.587, 0.114));
    if (shell < 0.5) {
        gold *= mix(0.84, 1.04, clamp(heat + 0.45 * skinLuma, 0.0, 1.0));
    }

    // Inner pass stays translucent between veins so the player's actual skin stays readable;
    // outer additive shell highlights the silhouette and moving ribbon crests cleanly.
    float bodyAlpha = 0.06 + 0.42 * ribbon + 0.45 * filigree + 0.34 * rim + 0.14 * secondary + 0.16 * flash + 0.22 * sparks;
    float shellAlpha = (0.04 + 0.26 * ribbon + 0.28 * filigree + 0.34 * sparks + 0.22 * flash) * (0.28 + 0.72 * rim) + 0.18 * rim;
    float alpha = (shell < 0.5 ? bodyAlpha : shellAlpha) * envelope * intensity * skin.a;

    if (alpha < 0.004) discard;
    fragColor = linear_fog(vec4(gold, clamp(alpha, 0.0, 0.95)), vertexDistance, FogStart, FogEnd, FogColor);
}
