#version 330
#extension GL_ARB_separate_shader_objects : require

#include <immersive_portals:portal_area.glsl>

layout(location = 0) in vec4 clipPosition;
layout(location = 1) in float clipDistance;

layout(location = 0) out vec4 fragColor;

void main() {
    if (clipDistance < 0.0) {
        discard;
    }

    fragColor = AreaColor;
    gl_FragDepth = portal_area_depth(clipPosition, gl_FragCoord.z);
}
