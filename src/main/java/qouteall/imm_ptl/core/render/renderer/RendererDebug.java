package qouteall.imm_ptl.core.render.renderer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Vector4f;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalRenderInfo;
import qouteall.imm_ptl.core.render.ViewAreaRenderer;
import qouteall.imm_ptl.core.render.ViewAreaRenderer.PortalArea;
import qouteall.imm_ptl.core.render.ViewAreaRenderer.RenderedView;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.context_management.RenderStates;

/**
 * The world inside the nearest portal covers the whole view.
 */
public class RendererDebug extends RendererUsingLayers {
    
    @Override
    protected void doRenderPortal(Portal portal, RenderedView outerView) {
        if (RenderStates.getRenderedPortalNum() != 0) {
            return;
        }
        
        PortalArea portalArea = ViewAreaRenderer.createPortalArea(portal, outerView);
        if (portalArea == null || !PortalRenderInfo.decideVisibility(portalArea)) {
            return;
        }
        
        PortalRendering.pushPortalLayer(portal);
        
        RenderTarget renderTarget = outerView.renderTarget();
        renderPortalContent(portal, renderTarget, () -> {
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                renderTarget.getColorTexture(), new Vector4f(1, 0, 1, 1),
                renderTarget.getDepthTexture(), RenderSystem.DEFAULT_DEPTH_CLEAR_VALUE
            );
        });
        
        PortalRendering.popPortalLayer();
    }
}
