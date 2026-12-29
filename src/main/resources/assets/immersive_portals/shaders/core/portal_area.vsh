#version 330
#extension GL_ARB_separate_shader_objects : require

#include <immersive_portals:portal_area.glsl>

layout(location = 0) in vec3 Position;

layout(location = 0) out vec4 clipPosition;
layout(location = 1) out float clipDistance;

void main() {
    clipPosition = ViewProjMat * vec4(Position, 1.0);
    clipDistance = dot(ClipPlane, vec4(Position, 1.0));

    // The portal area should not be clipped by the near plane when the camera is very close to the portal.
    // The real depth is written by the fragment shader.
    #ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    float z = (clipPosition.z + clipPosition.w * PORTAL_AREA_DEPTH_OFFSET) * PORTAL_AREA_DEPTH_SCALE;
    #else
    float z = clipPosition.w * 0.5;
    #endif
    gl_Position = vec4(clipPosition.x * GeometryFlipX, clipPosition.y, z, clipPosition.w);
}
