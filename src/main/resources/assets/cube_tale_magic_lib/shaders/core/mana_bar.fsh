#version 150

// UV: x across the bar, y = 0 top .. 1 bottom. Only the filled part is drawn by the CPU.
uniform float ManaTime;
uniform float ManaFill;

in vec2 texCoord;
out vec4 fragColor;

const vec3 BLUE = vec3(0.22, 0.56, 1.00);
const vec3 CYAN = vec3(0.45, 0.85, 1.00);
const vec3 PURPLE = vec3(0.62, 0.28, 0.95);
const vec3 DEEP = vec3(0.36, 0.12, 0.70);

void main() {
    float h = 1.0 - texCoord.y;                  // 0 bottom .. 1 top
    // Pixel-quantised so the shader keeps the 16px art feel.
    float px = floor(texCoord.x * 6.0) / 5.0;
    float py = floor(texCoord.y * 76.0) / 76.0;
    float wave = sin(py * 24.0 - ManaTime * 3.0 + px * 2.0) * 0.5 + 0.5;
    // Bottom purple, top blue; lower mana pulls the whole bar towards purple.
    float t = clamp(h * (0.4 + 0.6 * ManaFill) + 0.15 * wave - 0.075, 0.0, 1.0);
    vec3 color = mix(mix(DEEP, PURPLE, smoothstep(0.0, 0.35, t)), mix(BLUE, CYAN, wave * 0.4), smoothstep(0.3, 0.9, t));
    // Wide, faint scan region rising through the bar; soft edges via a smooth bell curve.
    float scan = fract(texCoord.y * 0.8 - ManaTime * 0.25) - 0.5;
    color += exp(-scan * scan * 18.0) * 0.08;
    if (px < 0.25) color *= 1.25;          // left highlight column
    else if (px > 0.9) color *= 0.72;      // right shade column
    float top = smoothstep(0.92, 1.0, 1.0 - abs(texCoord.y - (1.0 - ManaFill)) * 40.0);
    fragColor = vec4(min(color + top * 0.35, vec3(1.0)), 1.0);
}
