#version 150

// profile.y selects the primitive:
//   0     glowing stroke: profile.x = position across the stroke, -1..1 (0 = centre)
//   1     area fill: profile.x = radial fraction 0..1
//   2..3  sphere shell: profile.x = rim factor 0..1 (0 facing the camera, 1 at the silhouette),
//         profile.y - 2 = height fraction 0..1 from the bottom pole to the top pole
uniform float IndicatorTime;

in vec4 vertexColor;
in vec2 profile;
out vec4 fragColor;

void main() {
    float pulse = 0.88 + 0.12 * sin(IndicatorTime * 3.0);
    vec3 color = vertexColor.rgb;
    float alpha;
    if (profile.y < 0.5) {
        float d = abs(profile.x);
        // Crisp core in the middle third, soft exponential halo outside it.
        float core = 1.0 - smoothstep(0.26, 0.36, d);
        float halo = exp(-d * 5.0) * (1.0 - smoothstep(0.85, 1.0, d));
        color = mix(color, vec3(0.62, 0.80, 1.0), core * 0.45);
        alpha = vertexColor.a * clamp(core + halo * 0.55 * pulse, 0.0, 1.0);
    } else if (profile.y < 1.5) {
        // Area: faint centre, brighter towards the rim, slow ripple outward.
        float r = clamp(profile.x, 0.0, 1.0);
        float ripple = 0.5 + 0.5 * sin(r * 12.0 - IndicatorTime * 2.5);
        alpha = vertexColor.a * (0.18 + 0.55 * r * r + 0.10 * ripple) * pulse;
    } else {
        // Sphere shell: almost clear where it faces the camera, glowing towards the silhouette (Fresnel), with
        // soft bands drifting upward so the curvature reads in motion.
        float rim = clamp(profile.x, 0.0, 1.0);
        float h = clamp(profile.y - 2.0, 0.0, 1.0);
        float fresnel = rim * rim * rim;
        float bands = 0.5 + 0.5 * sin(h * 18.0 - IndicatorTime * 2.2);
        color = mix(color, vec3(1.0), fresnel * 0.35);
        alpha = vertexColor.a * (0.035 + 0.55 * fresnel + 0.05 * bands * (1.0 - fresnel)) * pulse;
    }
    if (alpha < 0.004) discard;
    fragColor = vec4(color, alpha);
}
