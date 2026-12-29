package qouteall.imm_ptl.core.compat.iris_compatibility;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.apache.commons.lang3.Validate;
import org.apache.commons.lang3.mutable.MutableObject;
import org.joml.Matrix4f;
import org.jetbrains.annotations.Nullable;
import qouteall.imm_ptl.core.render.PortalArrival;
import qouteall.imm_ptl.core.render.PortalPreparation;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.MyGameRenderer;
import qouteall.imm_ptl.core.render.ViewAreaRenderer;
import qouteall.imm_ptl.core.render.ViewAreaRenderer.PortalArea;
import qouteall.imm_ptl.core.render.ViewAreaRenderer.RenderedView;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;
import qouteall.imm_ptl.core.render.renderer.RendererUsingLayers;

import java.util.ArrayList;
import java.util.List;

/**
 * It's used when a shader pack is active.
 * <p>
 * A shader pack renders the world into its own textures and then does the post-processing of the whole screen.
 * So a portal can only be drawn after the outer view is fully finished.
 * Iris always outputs into the main render target. The finished views have to be copied out from it,
 * because it's overwritten when rendering the world inside a portal.
 */
@Environment(EnvType.CLIENT)
public class IrisPortalRenderer extends RendererUsingLayers {
    public static final IrisPortalRenderer instance = new IrisPortalRenderer();
    
    /**
     * The finished view of each nesting depth.
     */
    private final List<@Nullable RenderTarget> finishedViews = new ArrayList<>();
    
    protected IrisPortalRenderer() {
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(this::cleanup);
    }
    
    // nothing gets rendered in the middle of the rendering of the outer view
    @Override
    public boolean hasPortalToRender() {
        return false;
    }
    
    @Override
    public void onBeforeTranslucentRendering(Matrix4f modelView) {
        //nothing
    }
    
    // The view is finished now
    @Override
    public void onBeforeHandRendering(Matrix4f modelView) {
        Tasks tasks = findTasks();
        
        if (tasks.isEmpty() && (!PortalRendering.isRendering() || PortalPreparation.isPreparing())) {
            return;
        }
        
        RenderTarget mainTarget = client.gameRenderer.mainRenderTarget;
        RenderTarget finishedView = getFinishedViewTarget(WorldRenderInfo.getRenderingLayer());
        
        copyColor(mainTarget, finishedView);
        copyDepth(mainTarget, finishedView);
        
        renderPortals(tasks.portals(), RenderedView.getCurrent().withRenderTarget(finishedView));
        
        if (tasks.preparation() != null) {
            prepare(tasks.preparation(), RenderedView.getCurrent());
        }
        
        if (!PortalRendering.isRendering()) {
            copyColor(finishedView, mainTarget);
        }
    }
    
    @Override
    protected RenderTarget getInnerTarget(RenderedView outerView) {
        return client.gameRenderer.mainRenderTarget;
    }
    
    @Override
    protected void renderPortalView(PortalArea portalArea) {
        Portal portal = portalArea.portal();
        
        MutableObject<RenderedView> innerView = new MutableObject<>();
        
        PortalRendering.pushPortalLayer(portal);
        
        RenderTarget finishedInnerView = getFinishedViewTarget(WorldRenderInfo.getRenderingLayer() + 1);
        renderPortalContent(
            portal, client.gameRenderer.mainRenderTarget,
            () -> innerView.setValue(RenderedView.getCurrent().withRenderTarget(finishedInnerView))
        );
        
        PortalRendering.popPortalLayer();
        
        Validate.notNull(innerView.get(), "The world inside portal is not rendered");
        // The view inside the portal is a finished picture, so it cannot be fused with the outer view.
        if (PortalArrival.isDisplayed(portal)) {
            ViewAreaRenderer.drawInnerView(portalArea, innerView.get(), false);
        }
    }
    
    /**
     * The textures of the shader pack belong to the main render target.
     * To render the world into another render target, firstly render into the main one and then copy.
     */
    @Override
    public void invokeWorldRendering(
        WorldRenderInfo worldRenderInfo, RenderTarget renderTarget, @Nullable Runnable beforeLevelRendering
    ) {
        RenderTarget mainTarget = client.gameRenderer.mainRenderTarget;
        
        if (renderTarget == mainTarget) {
            IrisViewCounter.withNewView(
                () -> super.invokeWorldRendering(worldRenderInfo, renderTarget, beforeLevelRendering)
            );
            return;
        }
        
        Validate.isTrue(!PortalRendering.isRendering());
        Validate.isTrue(
            renderTarget.width == mainTarget.width && renderTarget.height == mainTarget.height,
            "The size of the render target is different to the main one"
        );
        
        // it's not used when rendering the world
        RenderTarget backup = getFinishedViewTarget(WorldRenderInfo.getRenderingLayer());
        copyColor(mainTarget, backup);
        copyDepth(mainTarget, backup);
        
        IrisViewCounter.withNewView(
            () -> MyGameRenderer.renderWorldNew(worldRenderInfo, mainTarget, beforeLevelRendering)
        );
        
        copyColor(mainTarget, renderTarget);
        copyDepth(mainTarget, renderTarget);
        
        copyColor(backup, mainTarget);
        copyDepth(backup, mainTarget);
    }
    
    private RenderTarget getFinishedViewTarget(int layer) {
        RenderTarget mainTarget = client.gameRenderer.mainRenderTarget;
        int width = mainTarget.width;
        int height = mainTarget.height;
        
        while (finishedViews.size() <= layer) {
            finishedViews.add(null);
        }
        
        RenderTarget result = finishedViews.get(layer);
        if (result == null) {
            result = new TextureTarget(
                "finished_view_" + layer, width, height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT
            );
            finishedViews.set(layer, result);
        }
        else if (result.width != width || result.height != height) {
            result.resize(width, height);
        }
        
        return result;
    }
    
    private void cleanup() {
        for (RenderTarget finishedView : finishedViews) {
            if (finishedView != null) {
                finishedView.destroyBuffers();
            }
        }
        finishedViews.clear();
    }
    
    protected static void copyColor(RenderTarget from, RenderTarget to) {
        copyTexture(from.getColorTexture(), to.getColorTexture());
    }
    
    protected static void copyDepth(RenderTarget from, RenderTarget to) {
        copyTexture(from.getDepthTexture(), to.getDepthTexture());
    }
    
    private static void copyTexture(GpuTexture from, GpuTexture to) {
        CommandEncoder commandEncoder = RenderSystem.getDevice().createCommandEncoder();
        commandEncoder.copyTextureToTexture(
            from, to, 0, 0, 0, 0, 0, from.getWidth(0), from.getHeight(0)
        );
    }
}
