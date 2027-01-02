#version 150

in vec3 Position;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform mat4 TextureMat;
uniform int FogShape;

out vec2 texCoord;
out float viewDistance;

void main() {
    vec4 viewPosition = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPosition;
    texCoord = (TextureMat * vec4(UV0, 0.0, 1.0)).xy;
    viewDistance = FogShape == 0 ? length(viewPosition.xyz)
        : max(length(viewPosition.xz), abs(viewPosition.y));
}
