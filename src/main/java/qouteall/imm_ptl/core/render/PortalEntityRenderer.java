package qouteall.imm_ptl.core.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.mc_utils.WireRenderingHelper;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;

@Environment(EnvType.CLIENT)
public class PortalEntityRenderer extends EntityRenderer<Portal, PortalEntityRenderer.PortalRenderState> {
    
    public static class PortalRenderState extends EntityRenderState {
        public @Nullable Portal portal;
        public @Nullable OverlayRendering.OverlayRenderState overlay;
    }
    
    public PortalEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
    }
    
    @Override
    public PortalRenderState createRenderState() {
        return new PortalRenderState();
    }
    
    @Override
    public void extractRenderState(Portal portal, PortalRenderState state, float partialTick) {
        super.extractRenderState(portal, state, partialTick);
        
        state.portal = portal;
        state.overlay = OverlayRendering.shouldRenderOverlay(portal) ?
            OverlayRendering.extractOverlay(portal) : null;
    }
    
    @Override
    public void submit(
        PortalRenderState state, PoseStack matrixStack,
        SubmitNodeCollector submitNodeCollector, CameraRenderState cameraState
    ) {
        if (state.overlay != null) {
            OverlayRendering.submitOverlay(state.overlay, matrixStack, submitNodeCollector);
        }
        
        Portal portal = state.portal;
        if (portal != null && IPGlobal.debugRenderPortalShapeMesh && !PortalRendering.isRendering()) {
            submitNodeCollector.submitCustomGeometry(
                matrixStack, RenderTypes.linesTranslucent(),
                (pose, vertexConsumer) -> {
                    PoseStack newMatrixStack = new PoseStack();
                    newMatrixStack.last().set(pose);
                    WireRenderingHelper.renderPortalShapeMeshDebug(
                        newMatrixStack, vertexConsumer, portal
                    );
                }
            );
        }
        
        super.submit(state, matrixStack, submitNodeCollector, cameraState);
    }
}
