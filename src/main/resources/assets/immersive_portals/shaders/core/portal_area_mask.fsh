#version 330
#extension GL_ARB_separate_shader_objects : require

#include <immersive_portals:portal_area.glsl>

uniform sampler2D InDepthSampler;

#ifdef FUSE_VIEW
uniform sampler2D InSampler;

layout(location = 0) out vec4 fragColor;
#endif

layout(location = 0) in vec4 clipPosition;
layout(location = 1) in float clipDistance;

// It makes the portal area of the view inside the portal ready to be rendered.
void main() {
    ivec2 samplePosition = portal_area_sample_position(gl_FragCoord.xy, textureSize(InDepthSampler, 0));
    float outerDepth = texelFetch(InDepthSampler, samplePosition, 0).r;

    if (clipDistance < 0.0 || portal_area_depth(clipPosition, gl_FragCoord.z) < outerDepth) {
        discard;
    }

    #ifdef FUSE_VIEW
    // the world inside the portal is rendered together with the outer world
    fragColor = vec4(texelFetch(InSampler, samplePosition, 0).rgb, 1.0);
    gl_FragDepth = portal_area_transform_depth(clipPosition, outerDepth);
    #else
    gl_FragDepth = 0.0;
    #endif
}
