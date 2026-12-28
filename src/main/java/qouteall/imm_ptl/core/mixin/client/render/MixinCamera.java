package qouteall.imm_ptl.core.mixin.client.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.ClientAvatarState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.render.CrossPortalEntityRenderer;
import qouteall.imm_ptl.core.render.CrossPortalViewRendering;
import qouteall.imm_ptl.core.render.MyGameRenderer;
import qouteall.imm_ptl.core.render.TransformationManager;

@Mixin(Camera.class)
public abstract class MixinCamera {
    @Shadow
    @Final
    private Minecraft minecraft;
    
    @Shadow
    private @Nullable Entity entity;
    
    @Shadow
    private Vec3 position;
    
    @Shadow
    protected abstract void setPosition(Vec3 position);
    
    @Shadow
    public abstract Matrix4f getViewRotationMatrix(Matrix4f dest);
    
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
    
    /**
     * Vanilla moves the projection when walking.
     * Move the camera instead (the picture is the same),
     * because the portals have to be rendered from the actual position of the camera.
     * {@link MixinGameRenderer} removes the movement of the projection.
     */
    @Inject(method = "alignWithEntity", at = @At("RETURN"))
    private void onAlignedWithEntity(float partialTicks, CallbackInfo ci) {
        if (!minecraft.options.bobView().get() || !(entity instanceof AbstractClientPlayer player)) {
            return;
        }
        
        ClientAvatarState avatarState = player.avatarState();
        float bob = avatarState.getInterpolatedBob(partialTicks);
        if (bob == 0) {
            return;
        }
        float phase = avatarState.getBackwardsInterpolatedWalkDistance(partialTicks) * (float) Math.PI;
        
        // same as GameRenderer.bobView
        Matrix4f viewMatrix = new Matrix4f()
            .rotateZ((float) Math.toRadians(Mth.sin(phase) * bob * 3.0F))
            .rotateX((float) Math.toRadians(Math.abs(Mth.cos(phase - 0.2F) * bob) * 5.0F))
            .mul(getViewRotationMatrix(new Matrix4f()));
        Vector3f offset = viewMatrix.invert().transformDirection(
            new Vector3f(Mth.sin(phase) * bob * 0.5F, -Math.abs(Mth.cos(phase) * bob), 0)
        );
        setPosition(position.subtract(offset.x, offset.y, offset.z));
    }
    
    // the camera can go through portals in third person view
    @WrapOperation(
        method = "getMaxZoom",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;clip(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;"
        )
    )
    private BlockHitResult wrapCameraClip(Level instance, ClipContext context, Operation<BlockHitResult> original) {
        return CrossPortalViewRendering.clipCameraPath(
            entity, instance, position, context.getFrom(), context.getTo(), original.call(instance, context)
        );
    }
}
