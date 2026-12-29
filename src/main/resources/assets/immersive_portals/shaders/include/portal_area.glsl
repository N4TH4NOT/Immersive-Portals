layout(std140) uniform PortalArea {
    mat4 ViewProjMat;
    // converts the depth between the projection of the outer view and the projection of the view inside the portal
    mat4 DepthTransformMat;
    vec4 ClipPlane;
    vec4 AreaColor;
    // -1 when drawing onto a horizontally flipped view
    float GeometryFlipX;
    // -1 when sampling from a horizontally flipped view
    float SampleFlipX;
};

// They keep the portal area between the near plane and the far plane.
const float PORTAL_AREA_DEPTH_SCALE = 1.0 / 65536.0;
const float PORTAL_AREA_DEPTH_OFFSET = 1.0 / 1024.0;

// The vertex shader moves the portal area to avoid near plane clipping. This is the real depth.
float portal_area_depth(vec4 clipPosition, float fragmentDepth) {
    #ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
    // It's more accurate than an interpolated position when the camera is very close to a large portal.
    // The portal area should not be behind the wall that it's on.
    float depth = fragmentDepth / PORTAL_AREA_DEPTH_SCALE - PORTAL_AREA_DEPTH_OFFSET;
    #else
    float depth = clipPosition.z / clipPosition.w * 0.5 + 0.5;
    #endif
    return clamp(depth, 0.0, 1.0);
}

ivec2 portal_area_sample_position(vec2 fragCoord, ivec2 size) {
    ivec2 position = ivec2(fragCoord);
    if (SampleFlipX < 0.0) {
        position.x = size.x - 1 - position.x;
    }
    return position;
}

// The depth is reversed. 0 is the farthest and means that nothing was drawn.
// 1 means that it's outside of the portal area.
float portal_area_transform_depth(vec4 clipPosition, float depth) {
    if (depth <= 0.0) {
        return 0.0;
    }
    vec4 transformed = DepthTransformMat * vec4(clipPosition.xy / clipPosition.w, depth, 1.0);
    return clamp(transformed.z / transformed.w, 0.0, 0.999999);
}
