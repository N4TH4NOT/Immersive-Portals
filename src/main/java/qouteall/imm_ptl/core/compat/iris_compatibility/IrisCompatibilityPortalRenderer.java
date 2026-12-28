package qouteall.imm_ptl.core.compat.iris_compatibility;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.ViewAreaRenderer.PortalArea;
import qouteall.imm_ptl.core.render.ViewAreaRenderer.RenderedView;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.context_management.RenderStates;

/**
 * Same as {@link IrisPortalRenderer} but it only renders the portals that are directly seen.
 */
@Environment(EnvType.CLIENT)
public class IrisCompatibilityPortalRenderer extends IrisPortalRenderer {
    
    public static final IrisCompatibilityPortalRenderer instance = new IrisCompatibilityPortalRenderer(false);
    public static final IrisCompatibilityPortalRenderer debugModeInstance =
        new IrisCompatibilityPortalRenderer(true);
    
    /**
     * In debug mode, the world inside the nearest portal covers the whole view.
     */
    public final boolean isDebugMode;
    
    private IrisCompatibilityPortalRenderer(boolean isDebugMode) {
        this.isDebugMode = isDebugMode;
    }
    
    @Override
    protected void doRenderPortal(Portal portal, RenderedView outerView) {
        if (PortalRendering.isRendering()) {
            //only support one-layer portal
            return;
        }
        
        if (isDebugMode && RenderStates.getRenderedPortalNum() != 0) {
            return;
        }
        
        super.doRenderPortal(portal, outerView);
    }
    
    @Override
    protected void renderPortalView(PortalArea portalArea) {
        if (!isDebugMode) {
            super.renderPortalView(portalArea);
            return;
        }
        
        PortalRendering.pushPortalLayer(portalArea.portal());
        renderPortalContent(portalArea.portal(), client.gameRenderer.mainRenderTarget, null);
        PortalRendering.popPortalLayer();
        
        copyColor(client.gameRenderer.mainRenderTarget, portalArea.outerView().renderTarget());
    }
}
