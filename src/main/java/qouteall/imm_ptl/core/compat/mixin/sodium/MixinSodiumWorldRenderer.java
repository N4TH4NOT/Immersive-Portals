package qouteall.imm_ptl.core.compat.mixin.sodium;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.trigger.CameraMovement;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import net.caffeinemc.mods.sodium.client.util.FogParameters;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisInterface;
import qouteall.imm_ptl.core.compat.sodium_compatibility.IESodiumRenderSectionManager;
import qouteall.imm_ptl.core.compat.sodium_compatibility.IESodiumUniformBufferManager;
import qouteall.imm_ptl.core.compat.sodium_compatibility.IESodiumWorldRenderer;
import qouteall.imm_ptl.core.compat.sodium_compatibility.PortalCullingFrustum;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumNestedView;

@Mixin(value = SodiumWorldRenderer.class, remap = false)
public class MixinSodiumWorldRenderer implements IESodiumWorldRenderer {
    @Shadow
    private Vector3d lastCameraPos;
    @Shadow
    private double lastCameraPitch;
    @Shadow
    private double lastCameraYaw;
    @Shadow
    private FogParameters lastFogParameters;
    @Shadow
    private Matrix4f cullMatrix;
    @Shadow
    private RenderSectionManager renderSectionManager;
    @Shadow
    private UniformBufferManager uniformBufferManager;
    
    @Unique
    private boolean ip_isFrameBegun = false;
    
    @Override
    public SodiumNestedView.WorldRendererState ip_getState() {
        return new SodiumNestedView.WorldRendererState(
            lastCameraPos, lastCameraPitch, lastCameraYaw, lastFogParameters,
            // it's mutated
            cullMatrix == null ? null : new Matrix4f(cullMatrix),
            uniformBufferManager == null ? null :
                ((IESodiumUniformBufferManager) uniformBufferManager).ip_getState(),
            renderSectionManager == null ? null :
                ((IESodiumRenderSectionManager) renderSectionManager).ip_getState()
        );
    }
    
    @Override
    public void ip_setState(SodiumNestedView.WorldRendererState state) {
        lastCameraPos = state.lastCameraPos();
        lastCameraPitch = state.lastCameraPitch();
        lastCameraYaw = state.lastCameraYaw();
        lastFogParameters = state.lastFogParameters();
        cullMatrix = state.cullMatrix();
        if (state.uniformState() != null) {
            ((IESodiumUniformBufferManager) uniformBufferManager).ip_setState(state.uniformState());
        }
        if (state.sectionManagerState() != null) {
            ((IESodiumRenderSectionManager) renderSectionManager).ip_setState(state.sectionManagerState());
        }
    }
    
    @Override
    public boolean ip_beginFrameIfNeeded() {
        boolean result = !ip_isFrameBegun;
        ip_isFrameBegun = true;
        return result;
    }
    
    @Override
    public void ip_onCameraTeleported() {
        if (renderSectionManager != null) {
            ((IESodiumRenderSectionManager) renderSectionManager).ip_discardVisibilityInfo();
        }
    }
    
    @Override
    public void ip_requestGraphUpdate() {
        if (renderSectionManager != null) {
            renderSectionManager.markGraphDirty();
        }
    }
    
    @Inject(method = "endFrame", at = @At("RETURN"))
    private void onEndFrame(CallbackInfo ci) {
        ip_isFrameBegun = false;
    }
    
    // some things must be done only once per frame, when none of the views in this dimension was prepared
    @Inject(method = "setupTerrain", at = @At("HEAD"))
    private void onSetupTerrain(CallbackInfo ci) {
        if (IrisInterface.invoker.isRenderingShadowMap()) {
            // Iris itself skips the things that must not be done for the shadow map.
            // They still have to be done for the view that is rendered after the shadow map
            SodiumNestedView.isBeginningFrame = !ip_isFrameBegun;
            return;
        }
        
        SodiumNestedView.isBeginningFrame = !ip_isWorldRendererShared() && ip_beginFrameIfNeeded();
    }
    
    @Unique
    private static boolean ip_isWorldRendererShared() {
        return SodiumNestedView.isCurrentWorldRendererShared();
    }
    
    // it removes the data of unloaded sections
    @WrapWithCondition(
        method = "setupTerrain",
        at = @At(
            value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/SodiumWorldRenderer;processChunkEvents()V"
        )
    )
    private boolean shouldProcessChunkEvents(SodiumWorldRenderer instance) {
        return !ip_isWorldRendererShared();
    }
    
    @WrapWithCondition(
        method = "setupTerrain",
        at = @At(
            value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSectionManager;notifyChangedCamera()V"
        )
    )
    private boolean shouldNotifyChangedCamera(RenderSectionManager instance) {
        // Sodium does not use new visibility results until the camera is stable.
        // The shadow maps of the views have different camera positions, so the camera would never be stable.
        // The visible sections of shadow maps are always determined again, so they don't need it.
        return !ip_isWorldRendererShared() && !IrisInterface.invoker.isRenderingShadowMap();
    }
    
    @WrapWithCondition(
        method = "setupTerrain",
        at = @At(
            value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSectionManager;prepareFrame(Lorg/joml/Vector3dc;)V"
        )
    )
    private boolean shouldPrepareFrame(RenderSectionManager instance, Vector3dc cameraPosition) {
        return SodiumNestedView.isBeginningFrame;
    }
    
    // the translucent blocks are sorted for the outer view
    @WrapWithCondition(
        method = "setupTerrain",
        at = @At(
            value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSectionManager;processGFNIMovement(Lnet/caffeinemc/mods/sodium/client/render/chunk/translucent_sorting/trigger/CameraMovement;)V"
        )
    )
    private boolean shouldProcessMovement(RenderSectionManager instance, CameraMovement movement) {
        return !ip_isWorldRendererShared();
    }
    
    @WrapWithCondition(
        method = "setupTerrain",
        at = @At(
            value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSectionManager;cleanupAndFlip(Lnet/caffeinemc/mods/sodium/client/render/chunk/UniformBufferManager;)V"
        )
    )
    private boolean shouldCleanupAndFlip(RenderSectionManager instance, UniformBufferManager uniforms) {
        return SodiumNestedView.isBeginningFrame;
    }
    
    // Inside portal, only render the sections that can be seen through the portal.
    // The visible sections of the outermost view are determined asynchronously and used in the following frames,
    // so don't change that.
    @ModifyArg(
        method = "setupTerrain",
        at = @At(
            value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSectionManager;prepareRenderTrees(Lnet/caffeinemc/mods/sodium/client/render/viewport/Viewport;Lnet/caffeinemc/mods/sodium/client/util/FogParameters;Z)V"
        )
    )
    private Viewport modifyViewportOfNestedView(Viewport viewport, @Local(name = "pos") Vector3d pos) {
        return SodiumNestedView.getCurrent() == null ? viewport : PortalCullingFrustum.apply(viewport, pos);
    }
    
    // don't render the sections that are covered by a portal
    @ModifyArg(
        method = "setupTerrain",
        at = @At(
            value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSectionManager;finalizeRenderLists(Lnet/minecraft/client/Camera;Lnet/caffeinemc/mods/sodium/client/render/viewport/Viewport;Lnet/caffeinemc/mods/sodium/client/util/FogParameters;Z)V"
        )
    )
    private Viewport modifyViewportOfOutermostView(Viewport viewport, @Local(name = "pos") Vector3d pos) {
        // things covered by a portal still cast shadows
        return SodiumNestedView.getCurrent() == null && !IrisInterface.invoker.isRenderingShadowMap() ?
            PortalCullingFrustum.apply(viewport, pos) : viewport;
    }
}
