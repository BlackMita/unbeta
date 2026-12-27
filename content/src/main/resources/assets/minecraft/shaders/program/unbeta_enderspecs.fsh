#version 150

// Enderspecs: the world in one colour (an Ender eye's green), washed out to white by glare.

uniform sampler2D DiffuseSampler;
uniform float Strength;   // 0 to 1: put on, taken off
uniform float Glare;      // 0 to 1: white
uniform vec3 Tint;

in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec3 c = texture(DiffuseSampler, texCoord).rgb;
    float l = pow(dot(c, vec3(0.299, 0.587, 0.114)), 0.85);
    // White stays white (so the white beyond, in third person, is pure white).
    vec3 mono = mix(min(Tint * l * 1.35, vec3(1.0)), vec3(1.0), smoothstep(0.88, 0.99, l));
    // Glare: bright parts go first, then everything.
    float g = clamp(Glare * (1.0 + l) , 0.0, 1.0);
    vec3 seen = mix(mono, vec3(1.0), g * g * (3.0 - 2.0 * g));
    fragColor = vec4(mix(c, seen, Strength), 1.0);
}
