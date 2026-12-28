package qouteall.imm_ptl.core.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.fog.FogData;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.McHelper;
import qouteall.imm_ptl.core.ducks.IEWorldRenderer;
import qouteall.imm_ptl.core.portal.Portal;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;

import java.nio.ByteBuffer;
import java.util.Objects;

@Environment(EnvType.CLIENT)
public class MyRenderHelper {
    
    public static final Minecraft client = Minecraft.getInstance();
    
    private static final BindGroupLayout PORTAL_AREA_INFO = BindGroupLayout.builder()
        .withUniform("PortalArea", UniformType.UNIFORM_BUFFER).build();
    private static final BindGroupLayout IN_SAMPLER = BindGroupLayout.builder()
        .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER).build();
    private static final BindGroupLayout IN_DEPTH_SAMPLER = BindGroupLayout.builder()
        .withUniform("InDepthSampler", UniformType.COMBINED_IMAGE_SAMPLER).build();
    
    // Minecraft uses reversed depth
    private static final DepthStencilState NEARER_OR_EQUAL =
        new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true);
    private static final DepthStencilState OVERWRITE_DEPTH =
        new DepthStencilState(CompareOp.ALWAYS_PASS, true);
    
    /**
     * Fill the portal area with one color.
     */
    public static final RenderPipeline PORTAL_AREA =
        portalAreaPipelineBuilder("portal_area", "portal_area")
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withDepthStencilState(NEARER_OR_EQUAL)
            .build();
    
    /**
     * Clear the depth of the visible portal area.
     */
    public static final RenderPipeline PORTAL_AREA_MASK =
        portalAreaPipelineBuilder("portal_area_mask", "portal_area_mask")
            .withBindGroupLayout(IN_DEPTH_SAMPLER)
            .withDepthStencilState(OVERWRITE_DEPTH)
            .build();
    
    /**
     * Copy the color and depth of the outer view into the visible portal area.
     */
    public static final RenderPipeline PORTAL_AREA_MASK_FUSE_VIEW =
        portalAreaPipelineBuilder("portal_area_mask_fuse_view", "portal_area_mask")
            .withShaderDefine("FUSE_VIEW")
            .withBindGroupLayout(IN_DEPTH_SAMPLER)
            .withBindGroupLayout(IN_SAMPLER)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withDepthStencilState(OVERWRITE_DEPTH)
            .build();
    
    /**
     * Draw the view inside the portal onto the portal area.
     */
    public static final RenderPipeline PORTAL_DRAW_FB_IN_AREA =
        portalAreaPipelineBuilder("portal_draw_fb_in_area", "portal_draw_fb_in_area")
            .withBindGroupLayout(IN_SAMPLER)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withDepthStencilState(NEARER_OR_EQUAL)
            .build();
    
    /**
     * Same as {@link #PORTAL_DRAW_FB_IN_AREA} but the depth of the things inside the portal is kept.
     */
    public static final RenderPipeline PORTAL_DRAW_FB_IN_AREA_FUSE_VIEW =
        portalAreaPipelineBuilder("portal_draw_fb_in_area_fuse_view", "portal_draw_fb_in_area")
            .withShaderDefine("FUSE_VIEW")
            .withBindGroupLayout(IN_SAMPLER)
            .withBindGroupLayout(IN_DEPTH_SAMPLER)
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withDepthStencilState(OVERWRITE_DEPTH)
            .build();
    
    private static RenderPipeline.Builder portalAreaPipelineBuilder(String name, String fragmentShader) {
        return RenderPipeline.builder()
            .withLocation(McHelper.newIdentifier("immersive_portals", "pipeline/" + name))
            .withVertexShader(McHelper.newIdentifier("immersive_portals", "core/portal_area"))
            .withFragmentShader(McHelper.newIdentifier("immersive_portals", "core/" + fragmentShader))
            .withBindGroupLayout(PORTAL_AREA_INFO)
            .withVertexBinding(0, DefaultVertexFormat.POSITION)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withCull(true);
    }
    
    // it will remove the light sections that are marked to be removed
    // if not, light data will cause minor memory leak
    // and wrongly remove the light data when the chunks get reloaded to client
    // this should not run before world rendering or the smooth lighting may become abnormal in section edge
    public static void lateUpdateLight() {
        if (!ClientWorldLoader.getIsInitialized()) {
            return;
        }
        
        ClientWorldLoader.getClientWorlds().forEach(world -> {
            if (!RenderStates.isDimensionRendered(world.dimension())) {
                world.getChunkSource().getLightEngine().runLightUpdates();
            }
        });
    }
    
    /**
     * Vanilla only uploads the section geometry of the current dimension.
     */
    public static void earlyRemoteUpload() {
        if (!ClientWorldLoader.getIsInitialized()) {
            return;
        }
        
        for (LevelRenderer worldRenderer : ClientWorldLoader.WORLD_RENDERER_MAP.values()) {
            SectionRenderDispatcher dispatcher = worldRenderer.sectionRenderDispatcher;
            if (worldRenderer != client.levelRenderer && dispatcher != null) {
                dispatcher.lock();
                try {
                    dispatcher.uploadTerrainBuffersToGpu();
                }
                finally {
                    dispatcher.unlock();
                }
            }
        }
    }
    
    public static void updateSectionsAfterRendering() {
        if (!ClientWorldLoader.getIsInitialized()) {
            return;
        }
        
        ClientWorldLoader.WORLD_RENDERER_MAP.forEach((dimension, worldRenderer) -> {
            if (worldRenderer.sectionRenderDispatcher == null) {
                // not yet rendered
                return;
            }
            
            ((IEWorldRenderer) worldRenderer).ip_compileDeferredSections();
            
            if (worldRenderer != client.levelRenderer) {
                consumeChunkChanges(
                    ClientWorldLoader.getWorld(dimension),
                    ClientWorldLoader.getWorldExtractor(dimension),
                    worldRenderer
                );
            }
            
            resumeSectionCompiling(worldRenderer.sectionRenderDispatcher);
        });
        
        if (!IPCGlobal.earlyRemoteUpload) {
            earlyRemoteUpload();
        }
    }
    
    /**
     * Vanilla updates {@link SectionOcclusionGraph} only when rendering the current dimension.
     * The graphs of other dimensions also need to know the loaded chunks,
     * otherwise some sections will be invisible after the player goes to that dimension.
     */
    private static void consumeChunkChanges(
        ClientLevel world, LevelExtractor worldExtractor, LevelRenderer worldRenderer
    ) {
        if (worldExtractor.shouldResetLevelRenderData || worldRenderer.viewArea() == null) {
            // the graph will be reset when being rendered for the first time
            return;
        }
        
        SectionOcclusionGraph graph = worldRenderer.sectionOcclusionGraph();
        ClientChunkCache chunkCache = world.getChunkSource();
        
        graph.updateLoadedChunks(chunkCache.addedLoadedChunks(), chunkCache.removedLoadedChunks());
        graph.updateEmptySections(chunkCache.addedEmptySections(), chunkCache.removedEmptySections());
        chunkCache.flipUpdateTrackingSets();
        
        // the graph will be fully updated when the player goes to that dimension
        SectionOcclusionGraph.GraphState graphState = graph.currentGraph.get();
        if (graphState != null) {
            graphState.sectionsToPropagateFrom.clear();
        }
    }
    
    /**
     * The section compiling tasks of all dimensions share the same buffers.
     * When there is no free buffer, a task is put back into the queue.
     * Vanilla then relies on another task of the same dimension to continue processing the queue after it finishes.
     */
    private static void resumeSectionCompiling(SectionRenderDispatcher dispatcher) {
        int taskNum = Math.min(dispatcher.getCompileQueueSize(), dispatcher.getFreeBufferCount());
        for (int i = 0; i < taskNum; i++) {
            dispatcher.executor.execute(dispatcher::runTask);
        }
    }
    
    /**
     * @return A slice of a transient buffer. It can only be used in the current frame.
     */
    public static GpuBufferSlice uploadUniform(ByteBuffer data) {
        GpuDevice device = RenderSystem.getDevice();
        return device.createCommandEncoder().transientMemory().uploadGpu(
            data, device.getDeviceInfo().limits().minUniformOffsetAlignment(), GpuBuffer.USAGE_UNIFORM
        );
    }
    
    public static void transformFogDistance(FogData fogData) {
        fogData.environmentalStart = transformFogDistance(fogData.environmentalStart);
        fogData.environmentalEnd = transformFogDistance(fogData.environmentalEnd);
        fogData.renderDistanceStart = transformFogDistance(fogData.renderDistanceStart);
        fogData.renderDistanceEnd = transformFogDistance(fogData.renderDistanceEnd);
        fogData.skyEnd = transformFogDistance(fogData.skyEnd);
        fogData.cloudEnd = transformFogDistance(fogData.cloudEnd);
    }
    
    public static float transformFogDistance(float value) {
        if (!WorldRenderInfo.isFogEnabled()) {
            return value * 23333;
        }
        
        // just disable fog for fuse-view portals for now
        if (PortalRendering.isRendering()) {
            Portal renderingPortal = PortalRendering.getRenderingPortal();
            
            if (renderingPortal.isFuseView()) {
                return value * 23333;
            }
        }
        
        // as non-fuse-view portals does not apply scale transformation to modelview,
        // there is no need to transform fog distance (both with and without sodium)
        
        return value;
    }
    
    /**
     * Draw the framebuffer in GUI. The coordinates are in GUI scale.
     */
    public static void drawFramebufferWithBounds(
        GuiGraphicsExtractor guiGraphics, RenderTarget textureProvider, boolean doUseAlphaBlend,
        int xMin, int xMax, int yMin, int yMax
    ) {
        // this is used for rendering a FB onto screen when the FB contains translucent things
        // the FB should initialize with zero color and zero alpha
        // MC's default blend func is: color = srcColor * srcAlpha + dstColor * (1-srcAlpha)
        // then the FB's rendered content would be fbColor = contentColor * contentAlpha
        // we want the roughly same effect of rendering the translucent thing directly onto current FB, so we want:
        // color = contentColor * contentAlpha + dstColor * (1-contentAlpha)
        // color = fbColor * 1 + dstColor * (1-contentAlpha)
        GuiPipeline pipeline = doUseAlphaBlend ?
            GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA : GuiPipeline.OPAQUE_TEXTURED_BACKGROUND;
        
        guiGraphics.innerBlit(
            pipeline,
            Objects.requireNonNull(textureProvider.getColorTextureView()),
            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST),
            xMin, yMin, xMax, yMax,
            0, 1, 1, 0,
            0xFFFFFFFF
        );
    }
}
