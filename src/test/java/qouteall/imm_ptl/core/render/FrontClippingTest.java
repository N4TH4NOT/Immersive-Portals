package qouteall.imm_ptl.core.render;

import org.joml.Matrix4f;
import org.joml.Vector4d;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FrontClippingTest {
    private static final float NEAR = 0.05f;
    private static final float FAR = 500;
    
    /** Minecraft uses reversed depth, so near and far are swapped. */
    private static Matrix4f createProjection(boolean zZeroToOne) {
        return new Matrix4f().setPerspective((float) Math.toRadians(70), 16f / 9, FAR, NEAR, zZeroToOne);
    }
    
    private static Vector4d createPlane(double nx, double ny, double nz, double px, double py, double pz) {
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        return new Vector4d(nx / length, ny / length, nz / length, -(nx * px + ny * py + nz * pz) / length);
    }
    
    /** A visible point is clipped by the new near plane if and only if it's on the clipped side of the plane. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void testClippedSide(boolean zZeroToOne) {
        Matrix4f projection = createProjection(zZeroToOne);
        // the plane is in front of the camera and faces away from it
        Vector4d plane = createPlane(0.4, 0.2, -1, 0, 0, -5);
        Matrix4f clipped = new Matrix4f(projection);
        FrontClipping.moveNearPlane(clipped, plane, zZeroToOne);
        
        Random random = new Random(1);
        int clippedNum = 0;
        int nonClippedNum = 0;
        for (int i = 0; i < 10000; i++) {
            float z = -0.1f - random.nextFloat() * 50;
            Vector4f point = new Vector4f((random.nextFloat() * 2 - 1) * -z, (random.nextFloat() * 2 - 1) * -z, z, 1);
            Vector4f before = projection.transform(new Vector4f(point));
            if (Math.abs(before.x) > before.w || Math.abs(before.y) > before.w) {
                continue; // out of the view
            }
            Vector4f after = clipped.transform(new Vector4f(point));
            assertEquals(before.x, after.x, 1e-3);
            assertEquals(before.y, after.y, 1e-3);
            assertEquals(before.w, after.w, 1e-3);
            
            double distance = plane.dot(point.x, point.y, point.z, 1);
            if (Math.abs(distance) < 0.01) {
                continue;
            }
            if (distance < 0) {
                clippedNum++;
                assertTrue(after.z > after.w, () -> "It should be clipped " + point);
            }
            else {
                nonClippedNum++;
                float farDepth = zZeroToOne ? 0 : -after.w;
                assertTrue(after.z <= after.w && after.z >= farDepth, () -> "It should not be clipped " + point);
            }
        }
        assertTrue(clippedNum > 100 && nonClippedNum > 100);
    }
    
    /** The depth must decrease along the view direction. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void testDepthOrder(boolean zZeroToOne) {
        Matrix4f projection = createProjection(zZeroToOne);
        FrontClipping.moveNearPlane(projection, createPlane(1, 0, -1, 0, 0, -3), zZeroToOne);
        float lastDepth = Float.POSITIVE_INFINITY;
        for (float z = -4; z > -200; z -= 1) {
            Vector4f clipPos = projection.transform(new Vector4f(z * -0.3f, z * 0.2f, z, 1));
            float depth = clipPos.z / clipPos.w;
            assertTrue(depth < lastDepth);
            lastDepth = depth;
        }
    }
    
    /** When the camera touches the portal, the projection must stay usable. */
    @Test
    public void testPlaneBehindCamera() {
        Matrix4f projection = createProjection(true);
        Matrix4f result = new Matrix4f(projection);
        FrontClipping.moveNearPlane(result, createPlane(0, 0, -1, 0, 0, 1), true);
        assertEquals(projection, result);
        FrontClipping.moveNearPlane(result, createPlane(0, 0, -1, 0, 0, -0.01), true);
        assertEquals(projection, result);
    }
}
