#version 330
#extension GL_ARB_separate_shader_objects : require

#include <immersive_portals:portal_area.glsl>

uniform sampler2D InSampler;

#ifdef FUSE_VIEW
uniform sampler2D InDepthSampler;
#endif

layout(location = 0) in vec4 clipPosition;
layout(location = 1) in float clipDistance;

layout(location = 0) out vec4 fragColor;

void main() {
    if (clipDistance < 0.0) {
        discard;
    }

    ivec2 samplePosition = portal_area_sample_position(gl_FragCoord.xy, textureSize(InSampler, 0));

    #ifdef FUSE_VIEW
    float innerDepth = texelFetch(InDepthSampler, samplePosition, 0).r;
    if (innerDepth >= 1.0) {
        // the portal area is not visible here
        discard;
    }
    gl_FragDepth = portal_area_transform_depth(clipPosition, innerDepth);
    #else
    gl_FragDepth = portal_area_depth(clipPosition, gl_FragCoord.z);
    #endif

    vec3 color = texelFetch(InSampler, samplePosition, 0).rgb;
    fragColor = vec4(mix(color, AreaColor.rgb, AreaColor.a), 1.0);
}
