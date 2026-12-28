package qouteall.imm_ptl.core.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.feature.FeatureRendererType;
import net.minecraft.client.renderer.feature.LeashFeatureRenderer;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.feature.ShadowFeatureRenderer;
import net.minecraft.client.renderer.feature.TextFeatureRenderer;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.apache.commons.lang3.Validate;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * When an entity is crossing a portal, the part that goes beyond the portal plane should not be rendered.
 * <p>
 * The vanilla shaders don't output clip distance and the graphics API doesn't have clipping plane,
 * and the entities are batched together, so the clipping is done by cutting the triangles when building the vertices.
 * <p>
 * Vanilla firstly submits the features of all entities as {@link SubmitNode}
 * and then {@link RenderTypeFeatureRenderer} builds the vertices.
 * So the clipping plane is firstly attached to the nodes.
 */
@Environment(EnvType.CLIENT)
public class FeatureClipping {
    // the name tags, the shadows and the leashes are not clipped
    private static final Set<FeatureRendererType<?>> UNAFFECTED_FEATURES = Set.of(
        TextFeatureRenderer.TYPE, ShadowFeatureRenderer.TYPE, LeashFeatureRenderer.TYPE
    );
    
    private static List<Vector4fc> planesForSubmitting = List.of();
    
    private static final Map<SubmitNode, List<Vector4fc>> planesOfNode = new IdentityHashMap<>();
    
    private static List<Vector4fc> planesForBuilding = List.of();
    private static @Nullable ClippingVertexConsumer currentConsumer;
    
    /**
     * The features submitted in the action will be clipped.
     *
     * @param planes The xyz is the normal, which points to the side that's not clipped.
     *               It's relative to the camera position, same as the submitted features.
     */
    public static void withClipping(List<Vector4fc> planes, Runnable submitting) {
        List<Vector4fc> oldPlanes = planesForSubmitting;
        planesForSubmitting = planes;
        try {
            submitting.run();
        }
        finally {
            planesForSubmitting = oldPlanes;
        }
    }
    
    public static void onSubmit(SubmitNode node) {
        if (!planesForSubmitting.isEmpty() && !UNAFFECTED_FEATURES.contains(node.featureType())) {
            planesOfNode.put(node, planesForSubmitting);
        }
    }
    
    /**
     * The vertices of all submitted features have been built.
     */
    public static void onFinishBuilding() {
        planesOfNode.clear();
    }
    
    /**
     * Separate the features by clipping plane.
     */
    public static <Submit extends SubmitNode> void buildGroup(
        List<Submit> submits, Consumer<List<Submit>> buildingFunc
    ) {
        if (planesOfNode.isEmpty()) {
            buildingFunc.accept(submits);
            return;
        }
        
        int begin = 0;
        while (begin < submits.size()) {
            List<Vector4fc> planes = planesOfNode.get(submits.get(begin));
            int end = begin + 1;
            while (end < submits.size() && planesOfNode.get(submits.get(end)) == planes) {
                end++;
            }
            
            planesForBuilding = planes == null ? List.of() : planes;
            try {
                buildingFunc.accept(submits.subList(begin, end));
                finishCurrentConsumer();
            }
            finally {
                planesForBuilding = List.of();
                currentConsumer = null;
            }
            
            begin = end;
        }
    }
    
    /**
     * It should be called before getting another vertex consumer because
     * getting another vertex consumer ends the building of the current one.
     */
    public static void finishCurrentConsumer() {
        if (currentConsumer != null) {
            currentConsumer.finish();
            currentConsumer = null;
        }
    }
    
    public static VertexConsumer wrapVertexConsumer(VertexConsumer vertexConsumer, RenderType renderType) {
        if (planesForBuilding.isEmpty()) {
            return vertexConsumer;
        }
        
        PrimitiveTopology topology = renderType.primitiveTopology();
        if (topology != PrimitiveTopology.QUADS && topology != PrimitiveTopology.TRIANGLES) {
            return vertexConsumer;
        }
        
        for (Vector4fc plane : planesForBuilding) {
            currentConsumer = new ClippingVertexConsumer(
                currentConsumer == null ? vertexConsumer : currentConsumer, topology, plane
            );
        }
        return currentConsumer;
    }
    
    public static class ClippingVertexConsumer implements VertexConsumer {
        private final VertexConsumer output;
        private final Vector4fc plane;
        private final int primitiveLength;
        
        private final Vertex[] vertices;
        private int vertexCount = 0;
        
        // clipping a convex polygon by a plane adds at most one vertex
        private final Vertex[] clippedVertices;
        private int clippedVertexCount = 0;
        
        public ClippingVertexConsumer(VertexConsumer output, PrimitiveTopology topology, Vector4fc plane) {
            Validate.isTrue(topology == PrimitiveTopology.QUADS || topology == PrimitiveTopology.TRIANGLES);
            
            this.output = output;
            this.plane = new Vector4f(plane);
            this.primitiveLength = topology.primitiveLength;
            this.vertices = createVertices(primitiveLength);
            this.clippedVertices = createVertices(primitiveLength + 1);
        }
        
        private static Vertex[] createVertices(int num) {
            Vertex[] result = new Vertex[num];
            for (int i = 0; i < num; i++) {
                result[i] = new Vertex();
            }
            return result;
        }
        
        private Vertex currentVertex() {
            Validate.isTrue(vertexCount > 0, "Not currently building vertex");
            return vertices[vertexCount - 1];
        }
        
        /**
         * The attributes are set after adding the vertex,
         * so the last vertex is known to be complete only when adding the next one or finishing.
         */
        public void finishPrimitive() {
            if (vertexCount == 0) {
                return;
            }
            Validate.isTrue(vertexCount == primitiveLength, "Incomplete primitive");
            
            clip();
            outputClipped();
            
            vertexCount = 0;
        }
        
        public void finish() {
            finishPrimitive();
            if (output instanceof ClippingVertexConsumer next) {
                next.finish();
            }
        }
        
        private void clip() {
            clippedVertexCount = 0;
            
            for (int i = 0; i < primitiveLength; i++) {
                Vertex curr = vertices[i];
                Vertex next = vertices[(i + 1) % primitiveLength];
                float currDistance = curr.getSignedDistance(plane);
                float nextDistance = next.getSignedDistance(plane);
                
                if (currDistance >= 0) {
                    clippedVertices[clippedVertexCount++].set(curr);
                }
                
                if ((currDistance >= 0) != (nextDistance >= 0)) {
                    if (clippedVertexCount == clippedVertices.length) {
                        // it's not convex
                        return;
                    }
                    
                    clippedVertices[clippedVertexCount++].setInterpolated(
                        curr, next, currDistance / (currDistance - nextDistance)
                    );
                }
            }
        }
        
        private void outputClipped() {
            if (clippedVertexCount < 3) {
                return;
            }
            
            // a polygon with N vertices can be split into N-2 triangles
            // a triangle is represented as a quad with two overlapped vertices
            int verticesPerOutput = primitiveLength - 2;
            for (int i = 1; i <= clippedVertexCount - 2; i += verticesPerOutput) {
                clippedVertices[0].outputTo(output);
                for (int j = 0; j <= verticesPerOutput; j++) {
                    clippedVertices[Math.min(i + j, clippedVertexCount - 1)].outputTo(output);
                }
            }
        }
        
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (vertexCount == primitiveLength) {
                finishPrimitive();
            }
            
            vertexCount++;
            currentVertex().begin(x, y, z);
            return this;
        }
        
        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            Vertex vertex = currentVertex();
            vertex.attributes |= Vertex.COLOR;
            vertex.r = r;
            vertex.g = g;
            vertex.b = b;
            vertex.a = a;
            return this;
        }
        
        @Override
        public VertexConsumer setColor(int color) {
            return setColor(color >> 16 & 255, color >> 8 & 255, color & 255, color >>> 24);
        }
        
        @Override
        public VertexConsumer setUv(float u, float v) {
            Vertex vertex = currentVertex();
            vertex.attributes |= Vertex.UV;
            vertex.u = u;
            vertex.v = v;
            return this;
        }
        
        @Override
        public VertexConsumer setUv1(int u, int v) {
            Vertex vertex = currentVertex();
            vertex.attributes |= Vertex.UV1;
            vertex.u1 = u;
            vertex.v1 = v;
            return this;
        }
        
        @Override
        public VertexConsumer setUv2(int u, int v) {
            Vertex vertex = currentVertex();
            vertex.attributes |= Vertex.UV2;
            vertex.u2 = u;
            vertex.v2 = v;
            return this;
        }
        
        @Override
        public VertexConsumer setUv3(float u, float v) {
            Vertex vertex = currentVertex();
            vertex.attributes |= Vertex.UV3;
            vertex.u3 = u;
            vertex.v3 = v;
            return this;
        }
        
        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            Vertex vertex = currentVertex();
            vertex.attributes |= Vertex.NORMAL;
            vertex.nx = x;
            vertex.ny = y;
            vertex.nz = z;
            return this;
        }
        
        @Override
        public VertexConsumer setLineWidth(float width) {
            Vertex vertex = currentVertex();
            vertex.attributes |= Vertex.LINE_WIDTH;
            vertex.lineWidth = width;
            return this;
        }
    }
    
    private static class Vertex {
        static final int COLOR = 1;
        static final int UV = 1 << 1;
        static final int UV1 = 1 << 2;
        static final int UV2 = 1 << 3;
        static final int UV3 = 1 << 4;
        static final int NORMAL = 1 << 5;
        static final int LINE_WIDTH = 1 << 6;
        
        int attributes;
        float x, y, z;
        float r, g, b, a;
        float u, v;
        float u1, v1;
        float u2, v2;
        float u3, v3;
        float nx, ny, nz;
        float lineWidth;
        
        void begin(float x, float y, float z) {
            this.attributes = 0;
            this.x = x;
            this.y = y;
            this.z = z;
        }
        
        float getSignedDistance(Vector4fc plane) {
            return x * plane.x() + y * plane.y() + z * plane.z() + plane.w();
        }
        
        void set(Vertex other) {
            setInterpolated(other, other, 0);
        }
        
        void setInterpolated(Vertex from, Vertex to, float progress) {
            attributes = from.attributes;
            x = lerp(from.x, to.x, progress);
            y = lerp(from.y, to.y, progress);
            z = lerp(from.z, to.z, progress);
            r = lerp(from.r, to.r, progress);
            g = lerp(from.g, to.g, progress);
            b = lerp(from.b, to.b, progress);
            a = lerp(from.a, to.a, progress);
            u = lerp(from.u, to.u, progress);
            v = lerp(from.v, to.v, progress);
            u1 = lerp(from.u1, to.u1, progress);
            v1 = lerp(from.v1, to.v1, progress);
            u2 = lerp(from.u2, to.u2, progress);
            v2 = lerp(from.v2, to.v2, progress);
            u3 = lerp(from.u3, to.u3, progress);
            v3 = lerp(from.v3, to.v3, progress);
            nx = lerp(from.nx, to.nx, progress);
            ny = lerp(from.ny, to.ny, progress);
            nz = lerp(from.nz, to.nz, progress);
            lineWidth = lerp(from.lineWidth, to.lineWidth, progress);
        }
        
        // unlike a + (b - a) * t, it does not change the value when both sides are the same
        private static float lerp(float from, float to, float progress) {
            return from == to ? from : from + (to - from) * progress;
        }
        
        void outputTo(VertexConsumer output) {
            output.addVertex(x, y, z);
            if ((attributes & COLOR) != 0) {
                output.setColor(Math.round(r), Math.round(g), Math.round(b), Math.round(a));
            }
            if ((attributes & UV) != 0) {
                output.setUv(u, v);
            }
            if ((attributes & UV1) != 0) {
                output.setUv1(Math.round(u1), Math.round(v1));
            }
            if ((attributes & UV2) != 0) {
                output.setUv2(Math.round(u2), Math.round(v2));
            }
            if ((attributes & UV3) != 0) {
                output.setUv3(u3, v3);
            }
            if ((attributes & NORMAL) != 0) {
                output.setNormal(nx, ny, nz);
            }
            if ((attributes & LINE_WIDTH) != 0) {
                output.setLineWidth(lineWidth);
            }
        }
    }
}
