#version 150

uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float GlintAlpha;
uniform float FogStart;
uniform float FogEnd;
uniform float WeaveTone;

in vec2 texCoord;
in float viewDistance;

out vec4 fragColor;

void main() {
    vec4 glint = texture(Sampler0, texCoord);
    // Extract the moving glint's brightness as opacity, ignoring its original color.
    float intensity = max(glint.r, max(glint.g, glint.b)) * glint.a;
    float fade = 1.0 - smoothstep(FogStart, max(FogEnd, FogStart + 0.001), viewDistance);
    float alpha = clamp(intensity * 0.78 * GlintAlpha * ColorModulator.a * fade, 0.0, 1.0);
    fragColor = vec4(vec3(WeaveTone), alpha);
}
