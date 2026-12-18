#version 150

#moj_import <fog.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

out vec2 skinUV;
out vec3 localPos;
out vec3 viewPosition;
out vec3 viewNormal;
out float vertexDistance;
flat out float phase;
flat out float shell;
flat out float intensity;

void main() {
    phase = 1.0 - Color.a;
    shell = Color.g;
    intensity = Color.r;

    float normalLen = length(Normal);
    vec3 unitNormal = normalLen > 0.0001 ? (Normal / normalLen) : vec3(0.0, 1.0, 0.0);

    // Keep the inner layer flush with the skin and the outer aura tight so hard cube corners stay cohesive.
    float ripple = 0.5 + 0.5 * sin(Position.y * 10.0 - phase * 12.56637 + (Position.x + Position.z) * 5.0);
    float innerOffset = 0.003;
    float outerOffset = (0.013 + 0.008 * ripple) * (1.0 - 0.35 * phase);
    vec3 position = Position + unitNormal * mix(innerOffset, outerOffset, shell);

    vec4 view = ModelViewMat * vec4(position, 1.0);
    gl_Position = ProjMat * view;
    skinUV = UV0;
    localPos = Position;
    viewPosition = view.xyz;
    viewNormal = mat3(ModelViewMat) * unitNormal;
    vertexDistance = fog_distance(position, FogShape);
}
