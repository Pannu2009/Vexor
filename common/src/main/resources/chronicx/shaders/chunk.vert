#version 330 core
layout(location=0) in vec3 aPos;
layout(location=1) in vec4 aColor;
layout(location=2) in vec2 aUv;
layout(location=3) in vec2 aLight;
uniform mat4 uModelViewProjection;
uniform vec3 uChunkOffset;
uniform vec3 uCameraPosition;
out vec4 vColor; out vec2 vUv; out vec2 vLight; out float vFogDepth;
void main(){
  vec3 world = aPos + uChunkOffset;
  gl_Position = uModelViewProjection * vec4(world, 1.0);
  vColor = aColor; vUv = aUv; vLight = aLight / 15.0;
  vFogDepth = length(world);
}
