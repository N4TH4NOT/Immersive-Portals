package qouteall.imm_ptl.core.render.context_management;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.GlobalSettingsUniform;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.Lightmap;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.WorldBorderRenderer;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.apache.commons.lang3.Validate;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import qouteall.imm_ptl.core.IPCGlobal;

import java.util.ArrayList;
import java.util.List;

/**
 * The rendering objects that belong to one nesting depth of world rendering.
 * <p>
 * Vanilla extracts and renders the level once per frame, so the objects that hold the data of the current view
 * exist only once in {@link GameRenderer}, {@link LevelRenderer} and {@link LevelExtractor}.
 * The world inside a portal is rendered in the middle of the rendering of the outer view
 * and may be rendered by the same {@link LevelRenderer}, so these objects are replaced while it is being rendered.
 * <p>
 * The views of the same depth are rendered one after another. They can share the same context.
 */
@Environment(EnvType.CLIENT)
public class LayerRenderContext {
    private static final List<LayerRenderContext> contexts = new ArrayList<>();
    
    private final int layer;
    
    public final GameRenderState gameRenderState = new GameRenderState();
    public final Camera camera = new Camera();
    
    // Portal rendering and outer world rendering use different buffers.
    // The vertices of the outer view are uploaded before the rendering of the inner view begins, but drawn after it ends.
    private final RenderBuffers renderBuffers = new RenderBuffers(0);
    private final FeatureRenderDispatcher featureRenderDispatcher;
    private final SubmitNodeStorage submitNodeStorage = new SubmitNodeStorage();
    private final LevelTargetBundle targets = new LevelTargetBundle();
    private final ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections = new ObjectArrayList<>();
    private final ObjectArrayList<SectionRenderDispatcher.RenderSection> nearbyVisibleSections = new ObjectArrayList<>();
    private final WorldBorderRenderer worldBorderRenderer = new WorldBorderRenderer();
    private final WeatherEffectRenderer weatherEffectRenderer = new WeatherEffectRenderer();
    private final GlobalSettingsUniform globalSettingsUniform = new GlobalSettingsUniform();
    private final ProjectionMatrixBuffer levelProjectionMatrixBuffer;
    private final Lighting lighting = new Lighting();
    
    private final ProjectionMatrixBuffer skyProjectionMatrixBuffer;
    private @Nullable GpuBufferSlice skyProjection;
    
    /**
     * {@link net.minecraft.client.renderer.fog.FogRenderer} can only hold the fog parameters of one view per frame.
     */
    public @Nullable GpuBufferSlice fogBuffer;
    
    private @Nullable RenderTarget renderTarget;
    
    private boolean isInUse = false;
    
    private LayerRenderContext(int layer) {
        this.layer = layer;
        
        Minecraft client = Minecraft.getInstance();
        
        this.levelProjectionMatrixBuffer = new ProjectionMatrixBuffer("level inside portal " + layer);
        this.skyProjectionMatrixBuffer = new ProjectionMatrixBuffer("sky inside portal " + layer);
        this.featureRenderDispatcher = new FeatureRenderDispatcher(
            renderBuffers, client.getModelManager(), client.getAtlasManager(), client.font, gameRenderState
        );
    }
    
    public static void init() {
        IPCGlobal.CLIENT_CLEANUP_EVENT.register(LayerRenderContext::cleanup);
    }
    
    /**
     * @param layer The nesting depth. It begins from 1. The outermost view uses the vanilla objects.
     */
    public static LayerRenderContext get(int layer) {
        Validate.isTrue(layer >= 1, "The outermost view has no layer context");
        while (contexts.size() < layer) {
            contexts.add(new LayerRenderContext(contexts.size() + 1));
        }
        return contexts.get(layer - 1);
    }
    
    /**
     * @return The context of the view that's currently being rendered. Null for the outermost view.
     */
    public static @Nullable LayerRenderContext getCurrent() {
        int layer = WorldRenderInfo.getRenderingLayer();
        return layer == 0 ? null : get(layer);
    }
    
    public static void endFrame() {
        for (LayerRenderContext context : contexts) {
            context.renderBuffers.endFrame();
        }
    }
    
    private static void cleanup() {
        contexts.forEach(LayerRenderContext::close);
        contexts.clear();
    }
    
    private void close() {
        Validate.isTrue(!isInUse, "The layer context is being used");
        
        featureRenderDispatcher.close();
        renderBuffers.close();
        renderBuffers.fixedBufferPack().close();
        worldBorderRenderer.close();
        weatherEffectRenderer.close();
        globalSettingsUniform.close();
        levelProjectionMatrixBuffer.close();
        skyProjectionMatrixBuffer.close();
        lighting.close();
        if (renderTarget != null) {
            renderTarget.destroyBuffers();
        }
    }
    
    /**
     * The render target that the world inside portal is rendered to, before being drawn onto the portal area.
     */
    public RenderTarget getRenderTarget(int width, int height) {
        if (renderTarget == null) {
            renderTarget = new TextureTarget(
                "portal_layer_" + layer, width, height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT
            );
        }
        else if (renderTarget.width != width || renderTarget.height != height) {
            renderTarget.resize(width, height);
        }
        
        return renderTarget;
    }
    
    /**
     * The sky is not clipped, so it uses the projection without the clipping plane.
     */
    public void setSkyProjection(Matrix4f projection) {
        skyProjection = skyProjectionMatrixBuffer.getBuffer(projection);
    }
    
    public GpuBufferSlice getSkyProjection() {
        return Validate.notNull(skyProjection);
    }
    
    /**
     * Replace the objects of the outer view.
     *
     * @return The action that puts the objects of the outer view back.
     */
    public Runnable switchTo(
        GameRenderer gameRenderer, LevelRenderer levelRenderer, LevelExtractor levelExtractor,
        RenderTarget renderTarget, Lightmap lightmap
    ) {
        Validate.isTrue(!isInUse, "The layer context is being used");
        isInUse = true;
        
        GameRendererFields oldGameRendererFields = GameRendererFields.read(gameRenderer);
        LevelRendererFields oldLevelRendererFields = LevelRendererFields.read(levelRenderer);
        LevelRenderState oldExtractorState = levelExtractor.levelRenderState;
        
        visibleSections.clear();
        nearbyVisibleSections.clear();
        lighting.updateLevel(levelExtractor.level.dimensionType().cardinalLightType());
        
        new GameRendererFields(
            gameRenderState, camera, renderTarget, lightmap, featureRenderDispatcher,
            globalSettingsUniform, levelProjectionMatrixBuffer, lighting
        ).write(gameRenderer);
        new LevelRendererFields(
            featureRenderDispatcher, submitNodeStorage,
            gameRenderState.levelRenderState, gameRenderState.optionsRenderState,
            targets, visibleSections, nearbyVisibleSections,
            levelRenderer.cloudRenderer, worldBorderRenderer, weatherEffectRenderer, false
        ).write(levelRenderer);
        levelExtractor.levelRenderState = gameRenderState.levelRenderState;
        
        return () -> {
            levelExtractor.levelRenderState = oldExtractorState;
            oldLevelRendererFields.write(levelRenderer);
            oldGameRendererFields.write(gameRenderer);
            
            // don't keep the references to sections and entities until the next frame
            visibleSections.clear();
            nearbyVisibleSections.clear();
            gameRenderState.levelRenderState.reset();
            camera.reset();
            skyProjection = null;
            fogBuffer = null;
            
            isInUse = false;
        };
    }
    
    /**
     * The fields of {@link GameRenderer} that are related to the current view.
     */
    private record GameRendererFields(
        GameRenderState gameRenderState,
        Camera mainCamera,
        RenderTarget mainRenderTarget,
        Lightmap lightmap,
        FeatureRenderDispatcher featureRenderDispatcher,
        GlobalSettingsUniform globalSettingsUniform,
        ProjectionMatrixBuffer levelProjectionMatrixBuffer,
        Lighting lighting
    ) {
        static GameRendererFields read(GameRenderer gameRenderer) {
            return new GameRendererFields(
                gameRenderer.gameRenderState,
                gameRenderer.mainCamera,
                gameRenderer.mainRenderTarget,
                gameRenderer.lightmap,
                gameRenderer.featureRenderDispatcher,
                gameRenderer.globalSettingsUniform,
                gameRenderer.levelProjectionMatrixBuffer,
                gameRenderer.lighting
            );
        }
        
        void write(GameRenderer gameRenderer) {
            gameRenderer.gameRenderState = gameRenderState;
            gameRenderer.mainCamera = mainCamera;
            gameRenderer.mainRenderTarget = mainRenderTarget;
            gameRenderer.lightmap = lightmap;
            gameRenderer.featureRenderDispatcher = featureRenderDispatcher;
            gameRenderer.globalSettingsUniform = globalSettingsUniform;
            gameRenderer.levelProjectionMatrixBuffer = levelProjectionMatrixBuffer;
            gameRenderer.lighting = lighting;
        }
    }
    
    /**
     * The fields of {@link LevelRenderer} that are related to the current view.
     * The other fields are related to the dimension.
     */
    private record LevelRendererFields(
        FeatureRenderDispatcher featureRenderDispatcher,
        SubmitNodeStorage submitNodeStorage,
        LevelRenderState levelRenderState,
        OptionsRenderState optionsRenderState,
        LevelTargetBundle targets,
        ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections,
        ObjectArrayList<SectionRenderDispatcher.RenderSection> nearbyVisibleSections,
        CloudRenderer cloudRenderer,
        WorldBorderRenderer worldBorderRenderer,
        WeatherEffectRenderer weatherEffectRenderer,
        boolean currentFrameRendersEntityOutline
    ) {
        static LevelRendererFields read(LevelRenderer levelRenderer) {
            return new LevelRendererFields(
                levelRenderer.featureRenderDispatcher,
                levelRenderer.submitNodeStorage,
                levelRenderer.levelRenderState,
                levelRenderer.optionsRenderState,
                levelRenderer.targets,
                levelRenderer.visibleSections,
                levelRenderer.nearbyVisibleSections,
                levelRenderer.cloudRenderer,
                levelRenderer.worldBorderRenderer,
                levelRenderer.weatherEffectRenderer,
                levelRenderer.currentFrameRendersEntityOutline
            );
        }
        
        void write(LevelRenderer levelRenderer) {
            levelRenderer.featureRenderDispatcher = featureRenderDispatcher;
            levelRenderer.submitNodeStorage = submitNodeStorage;
            levelRenderer.levelRenderState = levelRenderState;
            levelRenderer.optionsRenderState = optionsRenderState;
            levelRenderer.targets = targets;
            levelRenderer.visibleSections = visibleSections;
            levelRenderer.nearbyVisibleSections = nearbyVisibleSections;
            levelRenderer.cloudRenderer = cloudRenderer;
            levelRenderer.worldBorderRenderer = worldBorderRenderer;
            levelRenderer.weatherEffectRenderer = weatherEffectRenderer;
            levelRenderer.currentFrameRendersEntityOutline = currentFrameRendersEntityOutline;
        }
    }
}
