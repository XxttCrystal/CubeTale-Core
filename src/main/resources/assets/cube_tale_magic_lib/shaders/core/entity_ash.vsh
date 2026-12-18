#version 150

in vec3 Position;
in vec4 Color;
in vec2 UV0;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 AshPose;
uniform vec3 AshOrigin;
out vec3 bodyPosition;
out vec4 vertexColor;
out vec2 texCoord;

void main() {
    // Keep the dissolve grid in frozen model coordinates, independent of the moving camera.
    bodyPosition = Position;
    vertexColor = Color;
    texCoord = UV0;
    gl_Position = ProjMat * ModelViewMat * AshPose * vec4(Position + AshOrigin, 1.0);
}
