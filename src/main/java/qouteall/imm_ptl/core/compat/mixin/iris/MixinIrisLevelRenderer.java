package qouteall.imm_ptl.core.compat.mixin.iris;

import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisInterface;
import qouteall.imm_ptl.core.render.MyGameRenderer;
import qouteall.imm_ptl.core.render.context_management.LayerRenderContext;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;

// The priority is lower than Iris, so it runs before Iris reads the matrix
@Mixin(value = LevelRenderer.class, priority = 900)
public class MixinIrisLevelRenderer {
    /**
     * With a shader pack, Iris moves the view bobbing from the projection matrix to the view matrix.
     * The view inside a mirror is horizontally flipped, and the view bobbing is applied before being flipped.
     * {@link MyGameRenderer#processLevelProjection(Matrix4f)}
     */
    @Inject(method = "render", at = @At("HEAD"))
    private void onBeginRender(
        GraphicsResourceAllocator resourceAllocator, boolean renderOutline, CameraRenderState cameraState,
        GpuBufferSlice fogBuffer, boolean consistentDepthRequired, CallbackInfo ci
    ) {
        LayerRenderContext layerContext = LayerRenderContext.getCurrent();
        if (layerContext == null || !PortalRendering.isRenderingOddNumberOfMirrors()
            || !IrisInterface.invoker.isShaders()
        ) {
            return;
        }
        
        Matrix4f originalViewMatrix = layerContext.camera.cachedViewRotMatrix;
        Matrix4f viewBobbing = new Matrix4f(cameraState.viewRotationMatrix)
            .mul(new Matrix4f(originalViewMatrix).invert());
        cameraState.viewRotationMatrix.set(
            viewBobbing.scaleLocal(-1, 1, 1).scale(-1, 1, 1).mul(originalViewMatrix)
        );
    }
}
