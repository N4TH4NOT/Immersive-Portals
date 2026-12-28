package qouteall.imm_ptl.core.render.renderer;

import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.ViewAreaRenderer.RenderedView;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;

/**
 * Same as {@link RendererUsingLayers} but it only renders the portals that are directly seen.
 */
public class RendererUsingFrameBuffer extends RendererUsingLayers {
    
    @Override
    public boolean hasPortalToRender() {
        return !PortalRendering.isRendering() && super.hasPortalToRender();
    }
    
    @Override
    protected void doRenderPortal(Portal portal, RenderedView outerView) {
        if (PortalRendering.isRendering()) {
            //only support one-layer portal
            return;
        }
        
        super.doRenderPortal(portal, outerView);
    }
}
