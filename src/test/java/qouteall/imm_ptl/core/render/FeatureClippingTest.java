package qouteall.imm_ptl.core.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FeatureClippingTest {
    /** Keeps the part where x is not negative. */
    private static final Vector4f PLANE = new Vector4f(1, 0, 0, 0);
    
    private static class Recorder implements VertexConsumer {
        /** x, y, z, u, red */
        final List<float[]> vertices = new ArrayList<>();
        
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            vertices.add(new float[]{x, y, z, 0, 0});
            return this;
        }
        
        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            vertices.getLast()[4] = r;
            return this;
        }
        
        @Override
        public VertexConsumer setColor(int color) {
            return setColor(color >> 16 & 255, color >> 8 & 255, color & 255, color >>> 24);
        }
        
        @Override
        public VertexConsumer setUv(float u, float v) {
            vertices.getLast()[3] = u;
            return this;
        }
        
        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }
        
        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }
        
        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }
        
        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
        
        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }
    
    private static List<float[]> clip(PrimitiveTopology topology, float[]... positions) {
        Recorder recorder = new Recorder();
        FeatureClipping.ClippingVertexConsumer consumer =
            new FeatureClipping.ClippingVertexConsumer(recorder, topology, PLANE);
        for (float[] pos : positions) {
            // the texture coordinate and the color are linear in x
            consumer.addVertex(pos[0], pos[1], 0)
                .setUv(pos[0] * 0.5f, 0)
                .setColor((int) (100 + pos[0] * 50), 0, 0, 255);
        }
        consumer.finishPrimitive();
        assertEquals(0, recorder.vertices.size() % topology.primitiveLength);
        for (float[] vertex : recorder.vertices) {
            assertTrue(vertex[0] >= 0);
            assertEquals(vertex[0] * 0.5f, vertex[3], 1e-5);
            assertEquals(100 + vertex[0] * 50, vertex[4], 1);
        }
        return recorder.vertices;
    }
    
    private static float getArea(List<float[]> vertices, int primitiveLength) {
        float area = 0;
        for (int start = 0; start < vertices.size(); start += primitiveLength) {
            for (int i = 0; i < primitiveLength; i++) {
                float[] a = vertices.get(start + i);
                float[] b = vertices.get(start + (i + 1) % primitiveLength);
                area += (a[0] * b[1] - b[0] * a[1]) / 2;
            }
        }
        return area;
    }
    
    @Test
    public void testNotClippedQuad() {
        List<float[]> result = clip(PrimitiveTopology.QUADS,
            new float[]{1, 0}, new float[]{2, 0}, new float[]{2, 1}, new float[]{1, 1});
        assertEquals(4, result.size());
        assertEquals(1, getArea(result, 4), 1e-5);
    }
    
    @Test
    public void testFullyClippedQuad() {
        assertEquals(0, clip(PrimitiveTopology.QUADS,
            new float[]{-2, 0}, new float[]{-1, 0}, new float[]{-1, 1}, new float[]{-2, 1}).size());
    }
    
    @Test
    public void testHalfClippedQuad() {
        List<float[]> result = clip(PrimitiveTopology.QUADS,
            new float[]{-1, 0}, new float[]{1, 0}, new float[]{1, 1}, new float[]{-1, 1});
        assertEquals(1, getArea(result, 4), 1e-5);
    }
    
    /** The result has 5 vertices, so it needs 2 quads. */
    @Test
    public void testQuadWithOneClippedCorner() {
        List<float[]> result = clip(PrimitiveTopology.QUADS,
            new float[]{-1, 0}, new float[]{1, -2}, new float[]{3, 0}, new float[]{1, 2});
        assertEquals(8, result.size());
        assertEquals(8 - 1, getArea(result, 4), 1e-5);
    }
    
    @Test
    public void testTriangles() {
        // two triangles, so finishing the first one is triggered by adding a vertex
        List<float[]> result = clip(PrimitiveTopology.TRIANGLES,
            new float[]{-1, 0}, new float[]{1, 0}, new float[]{1, 2},
            new float[]{-1, 0}, new float[]{1, 0}, new float[]{-1, 2});
        assertEquals(1.5 + 0.5, getArea(result, 3), 1e-5);
    }
}
