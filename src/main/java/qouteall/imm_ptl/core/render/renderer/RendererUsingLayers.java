package qouteall.imm_ptl.core.render.renderer;

import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.render.PortalPreparation;
import qouteall.imm_ptl.core.render.PortalArrival;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.Validate;
import org.apache.commons.lang3.mutable.MutableObject;
import org.joml.Matrix4f;
import qouteall.imm_ptl.core.CHelper;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalRenderInfo;
import qouteall.imm_ptl.core.render.ViewAreaRenderer;
import qouteall.imm_ptl.core.render.ViewAreaRenderer.PortalArea;
import qouteall.imm_ptl.core.render.ViewAreaRenderer.RenderedView;
import qouteall.imm_ptl.core.render.context_management.LayerRenderContext;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;

import java.util.List;

/**
 * The world inside a portal is rendered into the render target of that nesting depth
 * and then drawn onto the portal area of the outer view.
 * The portals inside portals are rendered recursively.
 */
public class RendererUsingLayers extends PortalRenderer {
    
    /** What should be rendered in the current view */
    protected record Tasks(List<Portal> portals, @Nullable PortalPreparation.Task preparation) {
        public boolean isEmpty() {
            return portals.isEmpty() && preparation == null;
        }
    }
    
    private @Nullable Tasks currentTasks = null;
    
    @Override
    public boolean hasPortalToRender() {
        currentTasks = findTasks();
        return !currentTasks.isEmpty();
    }
    
    protected Tasks findTasks() {
        List<Portal> portals = getPortalsToRender();
        Vec3 cameraPos = CHelper.getCurrentCameraPos();
        if (PortalPreparation.isPreparing()) {
            portals.removeIf(portal -> !PortalPreparation.isUnprepared(portal, cameraPos));
        }
        return new Tasks(portals, PortalPreparation.findTask(invisiblePortals, cameraPos));
    }
    
    @Override
    public void onBeforeTranslucentRendering(Matrix4f modelView) {
        // there are other views in this one
        Tasks tasks = currentTasks == null ? findTasks() : currentTasks;
        currentTasks = null;
        
        if (!tasks.portals.isEmpty()) {
            renderPortals(tasks.portals, RenderedView.getCurrent());
        }
        if (tasks.preparation != null) {
            prepare(tasks.preparation, RenderedView.getCurrent());
        }
    }
    
    protected void prepare(PortalPreparation.Task task, RenderedView outerView) {
        if (PortalRendering.getPortalLayer() + 1 > PortalRendering.getMaxPortalLayer()) {
            return;
        }
        PortalRendering.pushPortalLayer(task.portal());
        PortalPreparation.run(() -> preparePortalContent(task, getInnerTarget(outerView)));
        PortalRendering.popPortalLayer();
    }
    
    protected RenderTarget getInnerTarget(RenderedView outerView) {
        RenderTarget outerTarget = outerView.renderTarget();
        return LayerRenderContext.get(WorldRenderInfo.getRenderingLayer() + 1)
            .getRenderTarget(outerTarget.width, outerTarget.height);
    }
    
    protected void renderPortals(List<Portal> portalsToRender, RenderedView outerView) {
        Profiler.get().push("render_portal_total");
        for (Portal portal : portalsToRender) {
            doRenderPortal(portal, outerView);
        }
        Profiler.get().pop();
    }
    
    @Override
    public void onHandRenderingEnded() {
        //nothing
    }
    
    @Override
    public void prepareRendering() {
        //nothing
    }
    
    @Override
    public void finishRendering() {
        //nothing
    }
    
    protected void doRenderPortal(Portal portal, RenderedView outerView) {
        if (shouldSkipRenderingInsideFuseViewPortal(portal)) {
            return;
        }
        
        ProfilerFiller profiler = Profiler.get();
        
        profiler.push("render_view_area");
        PortalArea portalArea = ViewAreaRenderer.createPortalArea(portal, outerView);
        boolean isVisible = portalArea != null && PortalRenderInfo.decideVisibility(portalArea);
        profiler.pop();
        
        if (!isVisible) {
            return;
        }
        
        if (PortalRendering.getPortalLayer() + 1 > PortalRendering.getMaxPortalLayer()) {
            if ((!portal.isFuseView() || IPGlobal.maxPortalLayer == 0) && PortalArrival.isDisplayed(portal)) {
                ViewAreaRenderer.fillPortalArea(portalArea, Vec3.ZERO);
            }
            return;
        }
        
        renderPortalView(portalArea);
    }
    
    protected void renderPortalView(PortalArea portalArea) {
        Portal portal = portalArea.portal();
        boolean isDisplayed = PortalArrival.isDisplayed(portal);
        RenderTarget innerTarget = getInnerTarget(portalArea.outerView());
        
        MutableObject<RenderedView> innerView = new MutableObject<>();
        
        PortalRendering.pushPortalLayer(portal);
        
        renderPortalContent(portal, innerTarget, () -> {
            innerView.setValue(RenderedView.getCurrent());
            ViewAreaRenderer.prepareInnerView(portalArea, innerView.getValue());
        });
        
        PortalRendering.popPortalLayer();
        
        Validate.notNull(innerView.getValue(), "The world inside portal is not rendered");
        if (isDisplayed) {
            ViewAreaRenderer.drawInnerView(portalArea, innerView.getValue(), portal.isFuseView());
        }
    }
    
    @Override
    protected boolean canRenderWithoutDisplaying() {
        return true;
    }
    
    public static boolean shouldSkipRenderingInsideFuseViewPortal(Portal portal) {
        if (!PortalRendering.isRendering()) {
            return false;
        }
        
        Portal renderingPortal = PortalRendering.getRenderingPortal();
        
        if (!renderingPortal.isFuseView()) {
            return false;
        }
        
        Vec3 cameraPos = CHelper.getCurrentCameraPos();
        
        Vec3 transformedCameraPos = portal
            .transformPoint(renderingPortal.transformPoint(cameraPos));
        
        // roughly test whether they are reverse portals
        return cameraPos.distanceToSqr(transformedCameraPos) < 0.1;
    }
}
