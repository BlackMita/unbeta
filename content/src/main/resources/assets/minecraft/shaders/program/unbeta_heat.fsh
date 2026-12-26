#version 150

// Heat Stroke: the picture ripples sideways in waves that climb the screen.

uniform sampler2D DiffuseSampler;
uniform float Strength;   // 0 to 10
uniform float Phase;      // seconds

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 uv = texCoord;
    // Slow, uneven swells, so neighbouring strips don't move as one.
    float swell = sin(uv.x * 7.0 + Phase * 0.6) * 1.4 + sin(uv.x * 17.0 - Phase * 0.9) * 0.7;
    float wave = sin(uv.y * 34.0 - Phase * 4.2 + swell) * 0.62
               + sin(uv.y * 63.0 - Phase * 6.5 - swell * 1.7) * 0.28
               + sin(uv.y * 121.0 - Phase * 9.0 + uv.x * 11.0) * 0.10;
    float bend = Strength * 0.0014;
    float edge = smoothstep(0.0, 0.03, uv.x) * smoothstep(0.0, 0.03, 1.0 - uv.x);   // nothing drawn in from past the sides
    vec2 at = uv + vec2(wave * bend * edge, cos(uv.y * 34.0 - Phase * 4.2 + swell) * bend * 0.25);
    fragColor = vec4(texture(DiffuseSampler, clamp(at, 0.001, 0.999)).rgb, 1.0);
}
