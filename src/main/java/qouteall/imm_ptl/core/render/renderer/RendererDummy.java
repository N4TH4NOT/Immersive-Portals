package qouteall.imm_ptl.core.render.renderer;

import org.joml.Matrix4f;

public class RendererDummy extends PortalRenderer {
    
    @Override
    public boolean hasPortalToRender() {
        return false;
    }
    
    @Override
    public void prepareRendering() {
    
    }
    
    @Override
    public void onBeforeTranslucentRendering(Matrix4f modelView) {
    
    }
    
    @Override
    public void onHandRenderingEnded() {
    
    }
    
    @Override
    public void finishRendering() {
    
    }
}
