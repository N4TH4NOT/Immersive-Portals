package qouteall.imm_ptl.core.compat.sodium_compatibility;

import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import net.caffeinemc.mods.sodium.client.render.viewport.frustum.Frustum;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.joml.FrustumIntersection;
import org.joml.Vector3d;
import qouteall.imm_ptl.core.compat.mixin.sodium.IESodiumViewport;
import qouteall.imm_ptl.core.render.FrustumCuller;

/**
 * Additionally culls the things that cannot be seen through the portal that's being rendered,
 * or the things that are covered by a portal.
 */
@Environment(EnvType.CLIENT)
public record PortalCullingFrustum(Frustum frustum, FrustumCuller culler) implements Frustum {
    
    public static Viewport apply(Viewport viewport, Vector3d cameraPos) {
        FrustumCuller culler = new FrustumCuller();
        culler.update(cameraPos.x, cameraPos.y, cameraPos.z);
        return new Viewport(
            new PortalCullingFrustum(((IESodiumViewport) (Object) viewport).ip_getFrustum(), culler),
            cameraPos
        );
    }
    
    private boolean isCulled(float x, float y, float z, float radius) {
        return culler.canDetermineInvisibleWithCameraCoord(
            x - radius, y - radius, z - radius, x + radius, y + radius, z + radius
        );
    }
    
    @Override
    public boolean testAab(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        return frustum.testAab(minX, minY, minZ, maxX, maxY, maxZ) &&
            !culler.canDetermineInvisibleWithCameraCoord(minX, minY, minZ, maxX, maxY, maxZ);
    }
    
    @Override
    public int intersectAab(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        int result = frustum.intersectAab(minX, minY, minZ, maxX, maxY, maxZ);
        if (result != FrustumIntersection.INSIDE && result != FrustumIntersection.INTERSECT) {
            return result;
        }
        if (culler.canDetermineInvisibleWithCameraCoord(minX, minY, minZ, maxX, maxY, maxZ)) {
            return FrustumIntersection.OUTSIDE;
        }
        // when it's fully inside, the things inside the box don't get tested
        return FrustumIntersection.INTERSECT;
    }
    
    @Override
    public boolean testSection(float x, float y, float z) {
        return frustum.testSection(x, y, z) && !isCulled(x, y, z, Viewport.CHUNK_SECTION_PADDED_RADIUS);
    }
    
    @Override
    public boolean testSectionExpanded(float x, float y, float z, float extend) {
        return frustum.testSectionExpanded(x, y, z, extend) &&
            !isCulled(x, y, z, Viewport.CHUNK_SECTION_PADDED_RADIUS + extend);
    }
}
