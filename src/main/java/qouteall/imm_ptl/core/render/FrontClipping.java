package qouteall.imm_ptl.core.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4d;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisInterface;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.q_misc_util.my_util.Plane;

/**
 * When rendering the world inside portal, the things between the camera and the portal destination should not be rendered.
 * The clipping is done by moving the near plane of the projection onto the clipping plane.
 * (Then it does not need to change every shader and does not rely on the graphics backend supporting custom clip distance.
 * It has the same effect as a custom clipping plane, except that the depth values are also changed.)
 */
@Environment(EnvType.CLIENT)
public class FrontClipping {
    
    /**
     * The clipping plane is slightly moved backward, to avoid clipping the blocks that touch the clipping plane.
     */
    public static final double ADJUSTMENT = 0.01;
    
    /**
     * The things on the surface of a block are scaled towards the camera, so that the surface doesn't hide them:
     * the blocks of {@code PortalSeam}, the cracks on them and the outline.
     * These offsets are as small as possible, see {@link #MAX_LAYER_OFFSET}.
     *
     * @see #getLayerScale
     */
    public static final float SEAM_OFFSET = 1 / 8192F;
    public static final float CRACKS_OFFSET = 2 / 8192F;
    /** The render type of the outline adds 2 / 8192. */
    public static final float OUTLINE_OFFSET = 1.5F / 8192F;
    
    /**
     * These things should also be visible if the surface is in the clipping plane, so it's moved backward by that.
     * What is behind the portal then becomes visible, but it's thinner than a pixel.
     */
    private static final double MAX_LAYER_OFFSET = 3.8 / 8192;
    
    /** If the camera is closer to the clipping plane then the depth is less exact, so the offsets have to be larger. */
    private static final double EXACT_DEPTH_DISTANCE = 0.1;
    
    /** The distance from the camera to the clipping plane of the view that is being rendered */
    private static double cameraDistance = Double.POSITIVE_INFINITY;
    
    /**
     * When the camera is very close to the clipping plane, a moved near plane would harm depth precision.
     */
    private static final double MIN_DISTANCE = 0.02;
    
    /**
     * @param projection The projection matrix that contains the view bobbing. It will be modified.
     * @param viewMatrix The matrix that converts from the world coordinate relative to the camera to the view coordinate.
     */
    public static void applyInnerClipping(Matrix4f projection, Matrix4fc viewMatrix, Vec3 cameraPos) {
        cameraDistance = Double.POSITIVE_INFINITY;
        
        if (IrisInterface.invoker.isShaders()) {
            // it's done in the shaders
            return;
        }
        
        Vector4d equation = getInnerClipEquation(cameraPos);
        
        if (equation == null) {
            return;
        }
        
        // a plane equation is transformed by the inverse transpose
        new Matrix4d(viewMatrix).invert().transpose().transform(equation);
        
        moveNearPlane(projection, equation, RenderSystem.getDevice().getDeviceInfo().isZZeroToOne());
    }
    
    /**
     * @return The equation of the clipping plane of the view that's being rendered,
     * in the coordinate whose origin is the camera. Null if there is no clipping.
     */
    public static @Nullable Vector4d getInnerClipEquation(Vec3 cameraPos) {
        if (!IPCGlobal.useFrontClipping || !IPGlobal.enableClippingMechanism) {
            return null;
        }
        
        if (!PortalRendering.isRendering()) {
            return null;
        }
        
        Plane clipping = PortalRendering.getActiveClippingPlane();
        
        return clipping == null ? null : getClipEquation(clipping, cameraPos, -getAdjustment(clipping, cameraPos));
    }
    
    /**
     * If the plane was always moved backward by {@link #ADJUSTMENT}, then a thin line of the blocks behind the portal
     * would be visible at the edges of blocks. So it's only moved to the surface of the blocks.
     */
    private static double getAdjustment(Plane clipping, Vec3 cameraPos) {
        Vec3 normal = clipping.normal();
        Direction direction = Direction.getApproximateNearest(normal.x, normal.y, normal.z);
        if (normal.dot(direction.getUnitVec3()) < 0.999999) {
            return ADJUSTMENT;
        }
        double coordinate = clipping.pos().get(direction.getAxis());
        double distanceToBlocks = (coordinate - Math.round(coordinate)) * direction.getAxisDirection().getStep();
        // the coordinates in the shaders are not exact
        double tolerance = 2.0E-5 + 4.0E-6 * clipping.pos().distanceTo(cameraPos) +
            MAX_LAYER_OFFSET * (Math.abs(clipping.getDistanceTo(cameraPos)) + EXACT_DEPTH_DISTANCE);
        return Math.min(
            ADJUSTMENT, tolerance + (distanceToBlocks > 0 && distanceToBlocks < ADJUSTMENT ? distanceToBlocks : 0)
        );
    }
    
    /**
     * @param offset for example {@link #SEAM_OFFSET}
     * @return the factor for scaling things towards the camera
     */
    public static float getLayerScale(float offset) {
        return 1 - offset * (float) Math.max(1, EXACT_DEPTH_DISTANCE / cameraDistance);
    }
    
    /**
     * @param adjustment The distance to move the plane along its normal
     * @return The equation of the plane in the coordinate whose origin is the camera.
     * It's positive on the non-clipped side. The normal of the plane points to the non-clipped side.
     */
    public static Vector4d getClipEquation(
        Plane clipping, Vec3 cameraPos, double adjustment
    ) {
        Vec3 planeNormal = clipping.normal();
        
        Vec3 planePos = clipping.pos()
            .add(planeNormal.scale(adjustment))
            .subtract(cameraPos);
        
        //equation: planeNormal * p + c > 0
        //-planeNormal * planePos = c
        double c = -planeNormal.dot(planePos);
        
        return new Vector4d(planeNormal.x, planeNormal.y, planeNormal.z, c);
    }
    
    /**
     * Same as "Oblique View Frustum Depth Projection and Clipping" by Eric Lengyel, for reversed depth.
     *
     * @param plane      The equation of the plane in the coordinate that the projection takes.
     * @param zZeroToOne Whether the normalized depth is from 0 to 1 or from -1 to 1. The far plane is at the lowest value.
     */
    public static void moveNearPlane(Matrix4f projection, Vector4d plane, boolean zZeroToOne) {
        Matrix4d inverse = new Matrix4d(projection).invert();
        
        // the view bobbing moves the camera
        @Nullable Vector4d actualCameraPos = getCameraPosFromInverseProjection(inverse);
        if (actualCameraPos != null) {
            double distance = -plane.dot(actualCameraPos);
            if (distance < MIN_DISTANCE) {
                // the plane is behind the camera or is near the camera
                return;
            }
            cameraDistance = distance;
        }
        
        // The far plane will intersect with the original far plane at the farthest corner of the non-clipped area
        Vector4d planeInClipSpace = new Matrix4d(inverse).transpose().transform(new Vector4d(plane));
        double farDepth = zZeroToOne ? 0 : -1;
        double cornerDistance = Math.abs(planeInClipSpace.x) + Math.abs(planeInClipSpace.y)
            + planeInClipSpace.z * farDepth + planeInClipSpace.w;
        if (cornerDistance <= 0) {
            // everything is clipped
            return;
        }
        double scale = (zZeroToOne ? 1 : 2) / cornerDistance;
        
        // near plane: clipZ = clipW, which means scale * plane = 0
        projection.m02((float) (projection.m03() - scale * plane.x));
        projection.m12((float) (projection.m13() - scale * plane.y));
        projection.m22((float) (projection.m23() - scale * plane.z));
        projection.m32((float) (projection.m33() - scale * plane.w));
        projection.determineProperties();
    }
    
    /**
     * @return null for orthographic projection
     */
    private static @Nullable Vector4d getCameraPosFromInverseProjection(Matrix4d inverseProjection) {
        Vector4d result = inverseProjection.transform(new Vector4d(0, 0, 1, 0));
        if (Math.abs(result.w) < 1.0E-6) {
            return null;
        }
        return result.div(result.w);
    }
}
