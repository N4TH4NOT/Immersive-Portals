package qouteall.imm_ptl.core.mixin.client.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import org.joml.Quaternionfc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.render.CrossPortalEntityRenderer;
import qouteall.imm_ptl.core.render.MyGameRenderer;
import qouteall.imm_ptl.core.render.TransformationManager;

@Mixin(Camera.class)
public abstract class MixinCamera {
    
    /**
     * It's only invoked for the outermost camera.
     * The others get the matrix in {@link MyGameRenderer}
     */
    @WrapOperation(
        method = "getViewRotationMatrix",
        at = @At(
            value = "INVOKE",
            target = "Lorg/joml/Matrix4f;rotation(Lorg/joml/Quaternionfc;)Lorg/joml/Matrix4f;",
            remap = false
        )
    )
    private Matrix4f wrapCameraTransformation(
        Matrix4f instance, Quaternionfc quat, Operation<Matrix4f> original
    ) {
        return TransformationManager.processTransformation(original.call(instance, quat));
    }
    
    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void onExtractRenderState(
        CameraRenderState cameraState, DeltaTracker deltaTracker, CallbackInfo ci
    ) {
        if (TransformationManager.isAnimationRunning()) {
            // the particles and the texts should face to the actual view direction
            cameraState.viewRotationMatrix.getNormalizedRotation(cameraState.orientation).conjugate();
        }
        
        if (TransformationManager.isIsometricView) {
            cameraState.projectionMatrix.set(TransformationManager.getIsometricProjection());
        }
    }
    
    @WrapOperation(
        method = "createCullFrustum",
        at = @At(
            value = "INVOKE",
            target = "Lorg/joml/Matrix4f;perspective(FFFFZ)Lorg/joml/Matrix4f;",
            remap = false
        )
    )
    private Matrix4f wrapGetProjectionForCulling(
        Matrix4f instance, float fov, float aspectRatio, float near, float far, boolean zZeroToOne,
        Operation<Matrix4f> original
    ) {
        if (TransformationManager.isIsometricView) {
            return TransformationManager.getIsometricProjectionForCulling();
        }
        return original.call(instance, fov, aspectRatio, near, far, zZeroToOne);
    }
    
    // to let the player be rendered when rendering portal
    @Inject(method = "isDetached", at = @At("HEAD"), cancellable = true)
    private void onIsThirdPerson(CallbackInfoReturnable<Boolean> cir) {
        if (CrossPortalEntityRenderer.shouldRenderPlayerDefault()) {
            cir.setReturnValue(true);
        }
    }
}
