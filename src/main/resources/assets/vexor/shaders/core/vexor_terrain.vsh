#version 330 core

// VEXOR terrain vertex shader. Original GLSL written for the vertex layout
// defined in draw.QuadVertexLayout (32-byte stride):
//   location 0: ivec3  position, i16 fixed point, 1/256 block, model-local
//   location 1: uint   flags (low 16 bits used)
//   location 2: vec2   uv, f32
//   location 3: vec4   colour, normalised u8 x4 (R first in memory)
//   location 4: uvec2  light levels, block then sky, each 0..15
//   location 5: vec3   normal, normalised i8 x3 (stored value / 127)
//   location 6: uint   material index (low 8 bits used)
// Attribute pointers must use the offsets from QuadVertexLayout.

layout(location = 0) in ivec3 inPosition;
layout(location = 1) in uint inFlags;
layout(location = 2) in vec2 inUv;
layout(location = 3) in vec4 inColour;
layout(location = 4) in uvec2 inLight;
layout(location = 5) in vec3 inNormal;
layout(location = 6) in uint inMaterial;

// Section origin minus camera position, in blocks. This uniform is the
// shader-side half of the coordinate rule: vertices stay model-local in
// the buffer, the origin is added here, once, camera-relative so f32
// precision holds far from the world origin.
uniform vec3 uSectionOriginMinusCamera;
uniform mat4 uViewProjection;

out vec2 vUv;
out vec4 vColour;
out vec2 vLightLevels; // block, sky, each normalised to 0..1
out vec3 vNormal;
flat out uint vFlags;
flat out uint vMaterial;
out float vDistance;

void main() {
    // 256 fixed-point steps per block, matching POSITION_STEPS_PER_BLOCK.
    vec3 local = vec3(inPosition) / 256.0;
    vec3 cameraRelative = local + uSectionOriginMinusCamera;

    gl_Position = uViewProjection * vec4(cameraRelative, 1.0);

    vUv = inUv;
    vColour = inColour;
    vLightLevels = vec2(inLight) / 15.0;
    vNormal = inNormal;
    vFlags = inFlags;
    vMaterial = inMaterial;
    vDistance = length(cameraRelative);
}
