package qouteall.imm_ptl.core.mixin.client.render.optimization;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisInterface;
import qouteall.imm_ptl.core.ducks.IEFrustum;
import qouteall.imm_ptl.core.render.FrustumCuller;

@Mixin(Frustum.class)
public class MixinFrustum implements IEFrustum {
    @Shadow
    private double camX;
    @Shadow
    private double camY;
    @Shadow
    private double camZ;
    
    @Shadow
    private Vector4f viewVector;
    
    /**
     * In {@link Frustum#offsetToFullyIncludeCameraCube(int)}
     * the camX, camY, camZ may get changed.
     * So we need to store the original value.
     * normal frustums can be moved back without wrongly culling anything
     * but the portal frustum may be tilted and moving it back may be wrong
     */
    @Unique
    private double portal_camX;
    @Unique
    private double portal_camY;
    @Unique
    private double portal_camZ;
    
    @Unique
    private FrustumCuller portal_frustumCuller;
    
    // copy the extra fields when copying frustum. The copy constructor also calls this
    @Inject(
        method = "set",
        at = @At("RETURN")
    )
    private void onFrustumCopy(Frustum other, CallbackInfo ci) {
        MixinFrustum otherFrustum = (MixinFrustum) (Object) other;
        portal_camX = otherFrustum.portal_camX;
        portal_camY = otherFrustum.portal_camY;
        portal_camZ = otherFrustum.portal_camZ;
        portal_frustumCuller = otherFrustum.portal_frustumCuller;
    }
    
    @Inject(
        method = "prepare",
        at = @At("TAIL")
    )
    private void onSetOrigin(double double_1, double double_2, double double_3, CallbackInfo ci) {
        if (IrisInterface.invoker.isRenderingShadowMap()) {
            return;
        }
        
        // the copies of the frustum share the culler, so don't update the existing one
        portal_frustumCuller = new FrustumCuller();
        portal_frustumCuller.update(camX, camY, camZ);
        
        portal_camX = camX;
        portal_camY = camY;
        portal_camZ = camZ;
    }
    
    @Inject(
        method = "cubeInFrustum(DDDDDD)I",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onCubeInFrustum(
        double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
        CallbackInfoReturnable<Integer> cir
    ) {
        if (ip_canDetermineInvisibleWithCamCoord(
            (float) (minX - portal_camX),
            (float) (minY - portal_camY),
            (float) (minZ - portal_camZ),
            (float) (maxX - portal_camX),
            (float) (maxY - portal_camY),
            (float) (maxZ - portal_camZ)
        )) {
            // a non-negative value means that it's outside of the plane with that index
            cir.setReturnValue(FrustumIntersection.PLANE_NX);
        }
    }
    
    // with scaling transformation, the view vector may be not unit-len
    @Inject(
        method = "calculateFrustum",
        at = @At("RETURN")
    )
    private void onCalculateFrustumReturn(
        Matrix4fc modelView, Matrix4f projection, CallbackInfo ci
    ) {
        viewVector.normalize();
    }
    
    @Override
    public boolean ip_canDetermineInvisibleWithCamCoord(
        float minX, float minY, float minZ, float maxX, float maxY, float maxZ
    ) {
        if (portal_frustumCuller == null) {
            return false;
        }
        return portal_frustumCuller.canDetermineInvisibleWithCameraCoord(
            minX, minY, minZ, maxX, maxY, maxZ
        );
    }
    
    @Override
    public Vec3 ip_getViewVec3() {
        return new Vec3(
            viewVector.x(),
            viewVector.y(),
            viewVector.z()
        );
    }
}
