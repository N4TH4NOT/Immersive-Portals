package qouteall.imm_ptl.core.render;

import qouteall.imm_ptl.core.portal.shape.RectangularPortalShape;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.fog.FogData;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.buffers.TransientMemory;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4d;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;
import qouteall.imm_ptl.core.portal.Mirror;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.portal.PortalExtension;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.q_misc_util.my_util.Plane;
import qouteall.q_misc_util.my_util.TriangleConsumer;

import java.nio.ByteBuffer;

/**
 * The world inside a portal is rendered into another render target and then gets drawn onto the portal area.
 * <p>
 * Only the visible portal area of that render target is rendered.
 * There is no stencil buffer. The depth buffer does the same thing:
 * outside of the visible portal area the depth is the nearest, so that nothing can be drawn there.
 */
@Environment(EnvType.CLIENT)
public class ViewAreaRenderer {
    private static final Minecraft client = Minecraft.getInstance();
    
    private static final int PORTAL_AREA_UBO_SIZE = new Std140SizeCalculator()
        .putMat4f().putMat4f().putVec4().putVec4().putFloat().putFloat()
        .get();
    
    /**
     * Minecraft uses reversed depth
     */
    private static final float NEAREST_DEPTH = 1.0f;
    
    /**
     * A portal can be exactly on the surface of a wall.
     * Scaling around the camera makes the portal be in front of the wall and does not change where it's displayed.
     */
    private static final double SURFACE_SCALE = 1 - 3.0E-4;
    
    /**
     * @param viewMatrix       Converts the world coordinate relative to the camera to the view coordinate
     * @param projectionMatrix {@link RenderStates#levelProjectionMatrix}
     * @param clippingPlane    The inner clipping plane of the portal that this view is in
     * @param isFlipped        The view inside a mirror is rendered with being horizontally flipped.
     *                         {@link MyGameRenderer}
     */
    public record RenderedView(
        RenderTarget renderTarget,
        Vec3 cameraPos,
        Matrix4fc viewMatrix,
        Matrix4fc projectionMatrix,
        @Nullable Plane clippingPlane,
        boolean isFlipped
    ) {
        /**
         * @return The view that's currently being rendered
         */
        public static RenderedView getCurrent() {
            CameraRenderState cameraState =
                client.gameRenderer.gameRenderState.levelRenderState.cameraRenderState;
            
            return new RenderedView(
                client.gameRenderer.mainRenderTarget,
                cameraState.pos,
                new Matrix4f(cameraState.viewRotationMatrix),
                new Matrix4f(RenderStates.levelProjectionMatrix),
                PortalRendering.isRendering() ? PortalRendering.getActiveClippingPlane() : null,
                PortalRendering.isRenderingOddNumberOfMirrors()
            );
        }
        
        public RenderedView withRenderTarget(RenderTarget newRenderTarget) {
            return new RenderedView(
                newRenderTarget, cameraPos, viewMatrix, projectionMatrix, clippingPlane, isFlipped
            );
        }
    }
    
    /**
     * The area of a portal that is being seen from the outer view.
     *
     * @param flippedVertices The same triangles in the opposite winding order
     * @param parts           Normally there is one part. {@link PortalArrival}
     */
    public record PortalArea(
        Portal portal,
        RenderedView outerView,
        GpuBufferSlice vertices,
        GpuBufferSlice flippedVertices,
        int vertexCount,
        List<PartVertices> parts
    ) {}
    
    public record PartVertices(int firstVertex, int vertexCount, float opacity) {}
    
    /**
     * @return null if the portal has no area to render
     */
    public static @Nullable PortalArea createPortalArea(Portal portal, RenderedView outerView) {
        Vec3 originRelativeToCamera = portal.getOriginPos().subtract(outerView.cameraPos());
        
        boolean needsFlippedVertices = portal instanceof Mirror;
        
        double scale = PortalExtension.get(portal).flickersOnBlocks ? 1 : SURFACE_SCALE;
        
        List<Vec3[]> triangles = new ArrayList<>();
        PortalOcclusion.VisibleArea visibleArea = PortalOcclusion.getVisibleArea(portal);
        if (visibleArea != null && portal.getPortalShape() instanceof RectangularPortalShape &&
            !(portal instanceof Mirror)
        ) {
            Vec3 cameraPos = outerView.cameraPos();
            Vec3 a = visibleArea.getPoint(portal, visibleArea.maxW(), visibleArea.maxH()).subtract(cameraPos);
            Vec3 b = visibleArea.getPoint(portal, visibleArea.minW(), visibleArea.maxH()).subtract(cameraPos);
            Vec3 c = visibleArea.getPoint(portal, visibleArea.maxW(), visibleArea.minH()).subtract(cameraPos);
            Vec3 d = visibleArea.getPoint(portal, visibleArea.minW(), visibleArea.minH()).subtract(cameraPos);
            triangles.add(new Vec3[]{a, b, c});
            triangles.add(new Vec3[]{b, d, c});
        }
        else portal.renderViewAreaMesh(
            originRelativeToCamera,
            (p0x, p0y, p0z, p1x, p1y, p1z, p2x, p2y, p2z) -> triangles.add(new Vec3[]{
                new Vec3(p0x, p0y, p0z), new Vec3(p1x, p1y, p1z), new Vec3(p2x, p2y, p2z)
            })
        );
        
        if (triangles.isEmpty()) {
            return null;
        }
        
        List<PortalArrival.AreaPart> areaParts =
            PortalArrival.getDisplayedParts(portal, triangles, outerView.cameraPos());
        if (areaParts == null || areaParts.isEmpty()) {
            areaParts = List.of(new PortalArrival.AreaPart(triangles, 1));
        }
        
        FloatArrayList vertexPositions = new FloatArrayList();
        FloatArrayList flippedVertexPositions = new FloatArrayList();
        List<PartVertices> parts = new ArrayList<>();
        for (PortalArrival.AreaPart areaPart : areaParts) {
            parts.add(new PartVertices(
                vertexPositions.size() / 3, areaPart.triangles().size() * 3, areaPart.opacity()
            ));
            for (Vec3[] triangle : areaPart.triangles()) {
                addVertex(vertexPositions, triangle[0], scale);
                addVertex(vertexPositions, triangle[1], scale);
                addVertex(vertexPositions, triangle[2], scale);
                
                if (needsFlippedVertices) {
                    addVertex(flippedVertexPositions, triangle[0], scale);
                    addVertex(flippedVertexPositions, triangle[2], scale);
                    addVertex(flippedVertexPositions, triangle[1], scale);
                }
            }
        }
        
        GpuBufferSlice vertices = uploadVertices(vertexPositions);
        return new PortalArea(
            portal, outerView,
            vertices,
            needsFlippedVertices ? uploadVertices(flippedVertexPositions) : vertices,
            vertexPositions.size() / 3,
            parts
        );
    }
    
    private static void addVertex(FloatArrayList list, Vec3 pos, double scale) {
        list.add((float) (pos.x * scale));
        list.add((float) (pos.y * scale));
        list.add((float) (pos.z * scale));
    }
    
    private static GpuBufferSlice uploadVertices(FloatArrayList vertexPositions) {
        TransientMemory transientMemory = RenderSystem.getDevice().createCommandEncoder().transientMemory();
        ByteBuffer buffer = transientMemory.allocateCpu((long) vertexPositions.size() * Float.BYTES, Float.BYTES);
        buffer.asFloatBuffer().put(vertexPositions.elements(), 0, vertexPositions.size());
        return transientMemory.uploadGpu(buffer, Float.BYTES, GpuBuffer.USAGE_VERTEX);
    }
    
    /**
     * Fill the portal area with one color.
     */
    public static void fillPortalArea(PortalArea portalArea, Vec3 color) {
        RenderedView outerView = portalArea.outerView();
        
        GpuBufferSlice uniform = uploadUniform(
            outerView, new Matrix4f(),
            new Vector4f((float) color.x, (float) color.y, (float) color.z, 1.0f),
            false, false
        );
        
        try (RenderPass renderPass = createRenderPass("Portal area", outerView.renderTarget())) {
            draw(renderPass, MyRenderHelper.PORTAL_AREA, uniform, portalArea.vertices(), 0, portalArea.vertexCount());
        }
    }
    
    /**
     * Make only the visible portal area of the inner view be able to be rendered.
     * It must be called before rendering anything in the inner view.
     */
    public static void prepareInnerView(PortalArea portalArea, RenderedView innerView) {
        RenderedView outerView = portalArea.outerView();
        RenderTarget outerTarget = outerView.renderTarget();
        RenderTarget innerTarget = innerView.renderTarget();
        boolean isFuseView = portalArea.portal().isFuseView();
        boolean flips = outerView.isFlipped() != innerView.isFlipped();
        
        GpuBufferSlice uniform = uploadUniform(
            outerView, getDepthTransformation(outerView, innerView), new Vector4f(), flips, flips
        );
        
        CommandEncoder commandEncoder = RenderSystem.getDevice().createCommandEncoder();
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        
        RenderPassDescriptor.Builder renderPassBuilder = RenderPassDescriptor.builder(
            () -> "Portal area mask",
            isFuseView ? RenderPassLayouts.COLOR_DEPTH : RenderPassLayouts.DEPTH_ONLY
        );
        if (isFuseView) {
            renderPassBuilder.withAttachment(innerTarget.getColorTextureView());
        }
        renderPassBuilder.withAttachment(innerTarget.getDepthTextureView(), NEAREST_DEPTH);
        
        try (RenderPass renderPass = commandEncoder.createRenderPass(renderPassBuilder.build())) {
            renderPass.setUniform("InDepthSampler", outerTarget.getDepthTextureView(), sampler);
            if (isFuseView) {
                renderPass.setUniform("InSampler", outerTarget.getColorTextureView(), sampler);
            }
            draw(
                renderPass,
                isFuseView ? MyRenderHelper.PORTAL_AREA_MASK_FUSE_VIEW : MyRenderHelper.PORTAL_AREA_MASK,
                uniform,
                flips ? portalArea.flippedVertices() : portalArea.vertices(),
                0, portalArea.vertexCount()
            );
        }
    }
    
    /**
     * Draw the rendered inner view onto the portal area of the outer view.
     *
     * @param isFuseView If true, only draw the things that were rendered in the inner view and also use their depth.
     */
    public static void drawInnerView(PortalArea portalArea, RenderedView innerView, boolean isFuseView) {
        RenderedView outerView = portalArea.outerView();
        RenderTarget innerTarget = innerView.renderTarget();
        boolean flips = outerView.isFlipped() != innerView.isFlipped();
        
        Matrix4f depthTransformation = getDepthTransformation(outerView, innerView).invert();
        if (flips) {
            // the shader provides the coordinate in the outer view
            depthTransformation.scale(-1, 1, 1);
        }
        
        // same as the sections that were just built
        FogData fogData = client.gameRenderer.gameRenderState.levelRenderState.cameraRenderState.fogData;
        Vector4f fogColor = new Vector4f(fogData.color);
        List<GpuBufferSlice> uniforms = new ArrayList<>();
        for (PartVertices part : portalArea.parts()) {
            fogColor.w = 1 - part.opacity();
            uniforms.add(uploadUniform(outerView, depthTransformation, fogColor, false, flips));
        }
        
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        
        try (RenderPass renderPass = createRenderPass("Portal content", outerView.renderTarget())) {
            renderPass.setUniform("InSampler", innerTarget.getColorTextureView(), sampler);
            if (isFuseView) {
                renderPass.setUniform("InDepthSampler", innerTarget.getDepthTextureView(), sampler);
            }
            for (int i = 0; i < uniforms.size(); i++) {
                PartVertices part = portalArea.parts().get(i);
                draw(
                    renderPass,
                    isFuseView ?
                        MyRenderHelper.PORTAL_DRAW_FB_IN_AREA_FUSE_VIEW : MyRenderHelper.PORTAL_DRAW_FB_IN_AREA,
                    uniforms.get(i), portalArea.vertices(), part.firstVertex(), part.vertexCount()
                );
            }
        }
    }
    
    private static RenderPass createRenderPass(String name, RenderTarget renderTarget) {
        return RenderSystem.getDevice().createCommandEncoder().createRenderPass(
            () -> name, RenderPassLayouts.COLOR_DEPTH,
            renderTarget.getColorTextureView(), renderTarget.getDepthTextureView()
        );
    }
    
    private static void draw(
        RenderPass renderPass, RenderPipeline pipeline,
        GpuBufferSlice uniform, GpuBufferSlice vertices, int firstVertex, int vertexCount
    ) {
        renderPass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, renderPass.activeSubpass()));
        renderPass.setUniform("PortalArea", uniform);
        renderPass.setVertexBuffer(0, vertices);
        renderPass.draw(vertexCount, 1, firstVertex, 0);
    }
    
    /**
     * For the fuse-view portals, a point seen from the outer view and the corresponding point inside the portal
     * have the same view coordinate, but the projections are different because of the clipping plane.
     *
     * @return The matrix that converts from the outer normalized device coordinate to the inner one.
     * The z is the depth in the depth texture.
     */
    private static Matrix4f getDepthTransformation(RenderedView outerView, RenderedView innerView) {
        Matrix4d toDepthTexture = new Matrix4d();
        if (!RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()) {
            toDepthTexture.translate(0, 0, 0.5).scale(1, 1, 0.5);
        }
        
        Matrix4d result = new Matrix4d(toDepthTexture).mul(new Matrix4d(innerView.projectionMatrix()));
        if (outerView.isFlipped() != innerView.isFlipped()) {
            result.scale(-1, 1, 1);
        }
        result.mul(new Matrix4d(outerView.projectionMatrix()).invert());
        result.mul(toDepthTexture.invert());
        
        return new Matrix4f(result);
    }
    
    private static GpuBufferSlice uploadUniform(
        RenderedView outerView, Matrix4fc depthTransformation, Vector4f color,
        boolean flipGeometry, boolean flipSample
    ) {
        Matrix4f viewProjection = new Matrix4f(outerView.projectionMatrix()).mul(outerView.viewMatrix());
        
        Plane clippingPlane = outerView.clippingPlane();
        Vector4d clipEquation = clippingPlane == null ?
            new Vector4d(0, 0, 0, 1) :
            FrontClipping.getClipEquation(clippingPlane, outerView.cameraPos(), 0);  // don't do adjustment
        
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer buffer = Std140Builder.onStack(stack, PORTAL_AREA_UBO_SIZE)
                .putMat4f(viewProjection)
                .putMat4f(depthTransformation)
                .putVec4(new Vector4f(clipEquation))
                .putVec4(color)
                .putFloat(flipGeometry ? -1 : 1)
                .putFloat(flipSample ? -1 : 1)
                .get();
            
            return MyRenderHelper.uploadUniform(buffer);
        }
    }
    
    public static void outputTriangle(
        TriangleConsumer vertexOutput, Vec3 center,
        Vec3 localXAxis, Vec3 localYAxis,
        double p0x, double p0y, double p1x, double p1y, double p2x, double p2y
    ) {
        vertexOutput.accept(
            center.x + p0x * localXAxis.x() + p0y * localYAxis.x(),
            center.y + p0x * localXAxis.y() + p0y * localYAxis.y(),
            center.z + p0x * localXAxis.z() + p0y * localYAxis.z(),
            center.x + p1x * localXAxis.x() + p1y * localYAxis.x(),
            center.y + p1x * localXAxis.y() + p1y * localYAxis.y(),
            center.z + p1x * localXAxis.z() + p1y * localYAxis.z(),
            center.x + p2x * localXAxis.x() + p2y * localYAxis.x(),
            center.y + p2x * localXAxis.y() + p2y * localYAxis.y(),
            center.z + p2x * localXAxis.z() + p2y * localYAxis.z()
        );
    }
    
    public static void outputFullQuad(
        TriangleConsumer vertexOutput, Vec3 posInPlayerCoordinate,
        Vec3 localXAxis, Vec3 localYAxis
    ) {
        outputTriangle(
            vertexOutput, posInPlayerCoordinate,
            localXAxis, localYAxis, 1, 1, -1, 1, 1, -1
        );
        outputTriangle(
            vertexOutput, posInPlayerCoordinate,
            localXAxis, localYAxis, -1, 1, -1, -1, 1, -1
        );
    }
}
