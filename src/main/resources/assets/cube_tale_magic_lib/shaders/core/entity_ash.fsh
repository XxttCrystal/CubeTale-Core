#version 150

uniform sampler2D Sampler0;
uniform float AshProgress;
uniform float AshBlackening;
uniform float AshSnow;
in vec3 bodyPosition;
in vec4 vertexColor;
in vec2 texCoord;
out vec4 fragColor;

float voxelNoise(vec3 cell) {
    return fract(sin(dot(cell, vec3(12.9898, 78.233, 37.719))) * 43758.5453);
}

void main() {
    vec4 skin = texture(Sampler0, texCoord) * vertexColor;
    if (skin.a < 0.1) discard;
    // One Minecraft model pixel per cell; opaque pieces disappear, rather than the whole body fading.
    float threshold = voxelNoise(floor(bodyPosition * 16.0 + vec3(0.03125)));
    if (AshProgress > threshold) discard;
    vec3 flakes = mix(vec3(0.65, 0.86, 1.0), vec3(1.0), threshold);
    vec3 color = mix(vec3(0.025, 0.027, 0.030), flakes, AshSnow);
    fragColor = vec4(mix(skin.rgb, color, clamp(AshBlackening, 0.0, 1.0)), skin.a);
}
