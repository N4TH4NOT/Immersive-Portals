package qouteall.imm_ptl.core.mixin.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumInterface;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.ducks.IEWorldRenderer;
import qouteall.imm_ptl.core.render.CrossPortalViewRendering;
import qouteall.imm_ptl.core.render.GuiPortalRendering;
import qouteall.imm_ptl.core.render.MyGameRenderer;
import qouteall.imm_ptl.core.render.MyRenderHelper;
import qouteall.imm_ptl.core.render.context_management.CloudContext;
import qouteall.imm_ptl.core.render.context_management.LayerRenderContext;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;
import qouteall.imm_ptl.core.render.renderer.PortalRenderer;

@Mixin(GameRenderer.class)
public abstract class MixinGameRenderer {
    @Shadow
    @Final
    private Minecraft minecraft;
    
    @Shadow
    private GameRenderState gameRenderState;
    
    @Unique
    private static boolean portal_isRenderingHand = false;
    
    // rendering the world (not triggered when rendering portal)
    @WrapOperation(
        method = "render",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel()V"
        )
    )
    private void wrapRenderingWorld(GameRenderer instance, Operation<Void> original) {
        ProfilerFiller profiler = Profiler.get();
        
        if (IPCGlobal.earlyRemoteUpload) {
            profiler.push("ip_early_remote_upload");
            MyRenderHelper.earlyRemoteUpload();
            profiler.pop();
        }
        
        PortalRenderer.switchToCorrectRenderer();
        
        IPCGlobal.renderer.prepareRendering();
        
        //special rendering in third person view
        if (CrossPortalViewRendering.renderCrossPortalView()) {
            ((IEWorldRenderer) minecraft.levelRenderer).ip_updateWithoutRendering();
        }
        else {
            original.call(instance);
        }
        
        IPCGlobal.renderer.finishRendering();
        
        RenderStates.onTotalRenderEnd();
        
        GuiPortalRendering._onGameRenderEnd();
        
        profiler.push("ip_update_sections");
        MyRenderHelper.updateSectionsAfterRendering();
        profiler.pop();
        
        if (IPCGlobal.lateClientLightUpdate) {
            profiler.push("ip_late_update_light");
            MyRenderHelper.lateUpdateLight();
            profiler.pop();
        }
    }
    
    @Inject(
        method = "render",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderBuffers;endFrame()V"
        )
    )
    private void onFrameEnded(CallbackInfo ci) {
        LayerRenderContext.endFrame();
        CloudContext.endFrame();
        for (LevelRenderer worldRenderer : ClientWorldLoader.WORLD_RENDERER_MAP.values()) {
            if (worldRenderer != Minecraft.getInstance().levelRenderer) {
                SodiumInterface.invoker.endFrame(worldRenderer);
            }
        }
    }
    
    @WrapOperation(
        method = "renderLevel",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"
        )
    )
    private GpuBufferSlice wrapUploadLevelProjection(
        ProjectionMatrixBuffer instance, Matrix4f projection, Operation<GpuBufferSlice> original
    ) {
        MyGameRenderer.processLevelProjection(projection);
        return original.call(instance, projection);
    }
    
    @Inject(
        method = "renderLevel",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"
        )
    )
    private void onBeforeHandRendering(CallbackInfo ci) {
        IPCGlobal.renderer.onBeforeHandRendering(
            new Matrix4f(gameRenderState.levelRenderState.cameraRenderState.viewRotationMatrix)
        );
    }
    
    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void onRenderCenterEnded(CallbackInfo ci) {
        IPCGlobal.renderer.onHandRenderingEnded();
    }
    
    // The world inside portal does not contain the hand and the overlays in front of the hand
    @Inject(method = "render3dHud", at = @At("HEAD"), cancellable = true)
    private void onRender3dHud(
        CameraRenderState cameraState, PlayerRenderState playerState,
        OptionsRenderState optionsState, boolean consistentDepthRequired,
        CallbackInfo ci
    ) {
        if (WorldRenderInfo.isRendering() && !WorldRenderInfo.getTopRenderInfo().doRenderHand) {
            // it's pushed in renderLevel
            Profiler.get().pop();
            ci.cancel();
        }
    }
    
    @Inject(method = "extractCamera", at = @At("RETURN"))
    private void onCameraExtracted(
        DeltaTracker deltaTracker, float worldPartialTicks, CallbackInfo ci
    ) {
        MyRenderHelper.transformFogDistance(
            gameRenderState.levelRenderState.cameraRenderState.fogData
        );
    }
    
    //resize all world renderers when resizing window
    @Inject(method = "resize", at = @At("RETURN"))
    private void onResized(int width, int height, CallbackInfo ci) {
        if (ClientWorldLoader.getIsInitialized()) {
            ClientWorldLoader.WORLD_RENDERER_MAP.values().stream()
                .filter(
                    worldRenderer -> worldRenderer != minecraft.levelRenderer
                )
                .forEach(
                    worldRenderer -> worldRenderer.resize(width, height)
                );
        }
    }
    
    @Inject(method = "renderItemInHand", at = @At("HEAD"))
    private void onRenderHandBegins(
        CameraRenderState cameraState, PlayerRenderState playerState,
        GpuTextureView depthTextureView, CallbackInfo ci
    ) {
        portal_isRenderingHand = true;
    }
    
    @Inject(method = "renderItemInHand", at = @At("RETURN"))
    private void onRenderHandEnds(
        CameraRenderState cameraState, PlayerRenderState playerState,
        GpuTextureView depthTextureView, CallbackInfo ci
    ) {
        portal_isRenderingHand = false;
    }
    
    @ModifyArg(
        method = "bobView",
        at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"),
        index = 0
    )
    private float modifyBobViewTranslateX(float f) {
        return ip_modifyBobViewTranslate(f);
    }
    
    @ModifyArg(
        method = "bobView",
        at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"),
        index = 1
    )
    private float modifyBobViewTranslateY(float f) {
        return ip_modifyBobViewTranslate(f);
    }
    
    @ModifyArg(
        method = "bobView",
        at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"),
        index = 2
    )
    private float modifyBobViewTranslateZ(float f) {
        return ip_modifyBobViewTranslate(f);
    }
    
    @Unique
    private static float ip_modifyBobViewTranslate(float f) {
        if (portal_isRenderingHand) {
            return f;
        }
        else {
            // the camera was already moved. see MixinCamera
            return 0;
        }
    }
    
    @WrapWithCondition(
        method = "bobView",
        at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;rotateDegrees(Lcom/mojang/math/Axis;F)V")
    )
    private boolean shouldRotateByViewBobbing(PoseStack instance, Axis axis, float angle) {
        return portal_isRenderingHand || WorldRenderInfo.isViewBobbingEnabled();
    }
}
