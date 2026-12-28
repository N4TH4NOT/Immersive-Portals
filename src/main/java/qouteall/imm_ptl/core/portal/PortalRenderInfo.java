package qouteall.imm_ptl.core.portal;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import qouteall.imm_ptl.core.render.ViewAreaRenderer.PortalArea;

/**
 * It decides whether it's necessary to render the world inside portal.
 */
@Environment(EnvType.CLIENT)
public class PortalRenderInfo {
    /**
     * The portals that are outside the frustum are already skipped before.
     * The Minecraft GPU abstraction has no occlusion query,
     * so a portal that is occluded by blocks is also rendered.
     */
    public static boolean decideVisibility(PortalArea portalArea) {
        return true;
    }
}
