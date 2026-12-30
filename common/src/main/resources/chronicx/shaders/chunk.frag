#version 330 core
uniform sampler2D uAtlas;
uniform float uAlphaCutoff;
uniform float uAmbient;
uniform float uSkyBrightness;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
in vec4 vColor; in vec2 vUv; in vec2 vLight; in float vFogDepth;
out vec4 fragColor;
void main(){
  vec4 tex = texture(uAtlas, vUv);
#ifdef CHRONICX_CUTOUT
  if (tex.a < uAlphaCutoff) discard;
#endif
  float light = max(uAmbient, max(vLight.x, vLight.y * uSkyBrightness));
  vec4 col = vec4(tex.rgb * vColor.rgb * light, tex.a * vColor.a);
  float fog = clamp((vFogDepth - uFogStart) / max(1.0, uFogEnd - uFogStart), 0.0, 1.0);
  fragColor = vec4(mix(col.rgb, uFogColor, fog), col.a);
}
