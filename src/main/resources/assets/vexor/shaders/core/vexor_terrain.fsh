#version 330 core

// VEXOR terrain fragment shader. Original GLSL; see vexor_terrain.vsh for
// the vertex layout this pairs with. Light curve and fog are defined
// behaviour but not yet tuned against the game (see docs/design/draw.md).

uniform sampler2D uAtlas;
uniform float uAlphaCutoff;   // 0 for opaque/translucent passes, >0 for cutout
uniform vec3 uSkyLightColour; // tint applied to the sky-light term
uniform vec3 uFogColour;
uniform float uFogStart;
uniform float uFogEnd;

in vec2 vUv;
in vec4 vColour;
in vec2 vLightLevels;
in vec3 vNormal;
flat in uint vFlags;
flat in uint vMaterial;
in float vDistance;

out vec4 outColour;

// Flag bits, mirroring draw.QuadPaint.
const uint FLAG_EMISSIVE = 2u;
const uint FLAG_PRESHADED = 4u;

void main() {
    vec4 texel = texture(uAtlas, vUv);
    vec4 base = texel * vColour;

    if (base.a < uAlphaCutoff) {
        discard;
    }

    float brightness;
    if ((vFlags & FLAG_EMISSIVE) != 0u) {
        brightness = 1.0;
    } else {
        // Simple two-term curve: block light is warm and local, sky light
        // carries the time-of-day tint. Squaring the normalised level
        // approximates the falloff players expect from torchlight.
        float blockTerm = vLightLevels.x * vLightLevels.x;
        float skyTerm = vLightLevels.y * vLightLevels.y;
        vec3 light = vec3(blockTerm) + uSkyLightColour * skyTerm;
        // Floor so unlit geometry is dark but never pure black.
        brightness = clamp(max(light.r, max(light.g, light.b)), 0.04, 1.0);
        base.rgb *= mix(vec3(brightness), light, 0.5);
    }

    if ((vFlags & FLAG_PRESHADED) == 0u && (vFlags & FLAG_EMISSIVE) == 0u) {
        // Cheap directional term for faces whose colour was not pre-shaded
        // at bake time: brighter facing up, darker facing down.
        float facing = clamp(vNormal.y * 0.25 + 0.85, 0.55, 1.1);
        base.rgb *= facing;
    }

    float fogFactor = smoothstep(uFogStart, uFogEnd, vDistance);
    base.rgb = mix(base.rgb, uFogColour, fogFactor);

    outColour = base;
}
