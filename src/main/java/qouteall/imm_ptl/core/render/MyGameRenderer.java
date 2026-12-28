package qouteall.imm_ptl.core.render;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Camera;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.WindowRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.SectionPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.ARGB;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPGlobal;
import qouteall.imm_ptl.core.block_manipulation.BlockManipulationClient;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisInterface;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumInterface;
import qouteall.imm_ptl.core.miscellaneous.IPVanillaCopy;
import qouteall.imm_ptl.core.render.context_management.CloudContext;
import qouteall.imm_ptl.core.render.context_management.DimensionRenderHelper;
import qouteall.imm_ptl.core.render.context_management.FogRendererContext;
import qouteall.imm_ptl.core.render.context_management.LayerRenderContext;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;

import java.util.concurrent.Future;

/**
 * Vanilla renders the world in two steps:
 * {@link GameRenderer#extract} puts everything that's going to be rendered into {@link GameRenderState}
 * and then {@link GameRenderer#render()} renders it.
 * When rendering a view inside a portal, both steps are done in the middle of the rendering of the outer view.
 * <p>
 * The view inside a mirror is rendered with being horizontally flipped.
 * Then the camera transformation only contains rotation, and it does not need to change face culling.
 * {@link ViewAreaRenderer} flips it back when drawing it onto the portal area.
 */
@Environment(EnvType.CLIENT)
public class MyGameRenderer {
    public static final Minecraft client = Minecraft.getInstance();
    
    // the vanilla visibility sections discovery code is multithreaded
    // after the player teleports through a portal, its result is not immediately available
    // so use IP's non-multi-threaded algorithm until then
    private static boolean vanillaTerrainSetupOverride = false;
    
    // it was started before the teleportation, so its result is not usable
    private static @Nullable Future<?> outdatedTerrainSetup = null;
    
    public static boolean enablePortalCaveCulling = true;
    
    private static @Nullable Runnable beforeLevelRendering = null;
    
    /**
     * It should be called after the player being teleported and before rendering.
     */
    public static void beginOverridingVanillaTerrainSetup(Vec3 newCameraPos) {
        LevelRenderer worldRenderer = client.levelRenderer;
        SectionOcclusionGraph graph = worldRenderer.sectionOcclusionGraph();
        
        SodiumInterface.invoker.onCameraTeleported(worldRenderer);
        
        vanillaTerrainSetupOverride = true;
        outdatedTerrainSetup = graph.fullUpdateTask;
        graph.invalidate();
        
        ViewArea viewArea = worldRenderer.viewArea();
        if (viewArea != null && viewArea.repositionCamera(SectionPos.of(newCameraPos))) {
            worldRenderer.worldBorderRenderer.invalidate();
        }
    }
    
    /**
     * @return Whether the result of vanilla becomes usable. It only returns true once.
     */
    public static boolean tryEndOverridingVanillaTerrainSetup() {
        if (!vanillaTerrainSetupOverride) {
            return false;
        }
        
        Future<?> task = client.levelRenderer.sectionOcclusionGraph().fullUpdateTask;
        if (task == null || task == outdatedTerrainSetup || !task.isDone()) {
            return false;
        }
        
        vanillaTerrainSetupOverride = false;
        outdatedTerrainSetup = null;
        return true;
    }
    
    public static boolean shouldOverrideVanillaTerrainSetup() {
        if (SodiumInterface.invoker.isSodiumPresent() || IrisInterface.invoker.isRenderingShadowMap()) {
            return false;
        }
        
        return WorldRenderInfo.isRendering()
            || vanillaTerrainSetupOverride
            || IPGlobal.alwaysOverrideTerrainSetup;
    }
    
    /**
     * @param renderTarget         The world will be rendered to it. Its content gets cleared,
     *                             except that when rendering the world inside portal, the depth is not cleared.
     * @param beforeLevelRendering It will be invoked after the camera and projection being determined
     *                             and before rendering anything.
     */
    public static void renderWorldNew(
        WorldRenderInfo worldRenderInfo,
        RenderTarget renderTarget,
        @Nullable Runnable beforeLevelRendering
    ) {
        WorldRenderInfo.pushRenderInfo(worldRenderInfo);
        
        switchAndRenderTheWorld(worldRenderInfo, renderTarget, beforeLevelRendering);
        
        WorldRenderInfo.popRenderInfo();
    }
    
    private static void switchAndRenderTheWorld(
        WorldRenderInfo worldRenderInfo,
        RenderTarget renderTarget,
        @Nullable Runnable newBeforeLevelRendering
    ) {
        ClientLevel newWorld = worldRenderInfo.world;
        ResourceKey<Level> newDimension = newWorld.dimension();
        GameRenderer gameRenderer = client.gameRenderer;
        
        LevelRenderer worldRenderer = ClientWorldLoader.getWorldRenderer(newDimension);
        LevelExtractor worldExtractor = ClientWorldLoader.getWorldExtractor(newDimension);
        DimensionRenderHelper helper = ClientWorldLoader.getDimensionRenderHelper(newDimension);
        LayerRenderContext layerContext = LayerRenderContext.getCurrent();
        
        // store old state
        boolean oldSmartCull = client.smartCull;
        ClientLevel oldWorld = client.level;
        LevelRenderer oldWorldRenderer = client.levelRenderer;
        LevelExtractor oldWorldExtractor = client.levelExtractor;
        ClientLevel oldParticleWorld = client.particleEngine.level;
        boolean oldNoClip = client.player.noPhysics;
        HitResult oldCrosshairTarget = client.hitResult;
        Camera oldCamera = gameRenderer.mainCamera();
        boolean oldIsRenderingLevel = RenderSystem.isRenderingLevel;
        GpuBufferSlice oldProjectionMatrixBuffer = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType oldProjectionType = RenderSystem.getProjectionType();
        Matrix4f oldLevelProjectionMatrix = RenderStates.levelProjectionMatrix;
        Matrix4f oldModelViewMatrix = RenderSystem.getModelViewMatrixCopy();
        GpuBufferSlice oldShaderFog = RenderSystem.getShaderFog();
        GpuBufferSlice oldShaderLights = RenderSystem.getShaderLights();
        GpuBuffer oldGlobalSettings = RenderSystem.getGlobalSettingsUniform();
        Runnable oldBeforeLevelRendering = beforeLevelRendering;
        
        Object irisPipeline = IrisInterface.invoker.getPipeline(worldRenderer);
        
        // switch (note: it will no longer switch the world that client player is in )
        Runnable layerRestoration = layerContext.switchTo(
            gameRenderer, worldRenderer, worldExtractor, renderTarget, helper.lightmapTexture
        );
        client.levelRenderer = worldRenderer;
        client.levelExtractor = worldExtractor;
        client.level = newWorld;
        client.particleEngine.level = newWorld;
        client.player.noPhysics = true;
        
        if (!enablePortalCaveCulling || !PortalRendering.shouldEnableSodiumCaveCulling()) {
            client.smartCull = false;
        }
        
        FogRendererContext.swappingManager.pushSwapping(newDimension);
        
        if (BlockManipulationClient.remotePointedDim == newDimension) {
            client.hitResult = BlockManipulationClient.remoteHitResult;
        }
        if (!PortalRendering.shouldRenderHitResult()) {
            client.hitResult = null;
        }
        
        Runnable sodiumRestoration = SodiumInterface.invoker.beginNestedView(
            worldRenderer, worldRenderInfo.renderDistance,
            WorldRenderInfo.isUsedByOuterView(newDimension)
        );
        
        IrisInterface.invoker.setPipeline(worldRenderer, null);
        
        RenderSystem.getModelViewStack().identity();
        beforeLevelRendering = newBeforeLevelRendering;
        
        // invoke rendering
        Profiler.get().push("render_portal_content");
        // The light data is applied to the world of the network handler, so that needs to be switched
        ClientWorldLoader.withSwitchedWorld(newWorld, newWorld::update);
        setupCamera(layerContext.camera, worldRenderInfo, renderTarget);
        helper.updateLightmapForPortalRendering();
        extractRenderState(layerContext.gameRenderState, layerContext.camera, worldRenderInfo, renderTarget);
        switchCloudRenderer(worldRenderer, layerContext.gameRenderState, newDimension);
        renderExtractedState(layerContext.gameRenderState);
        Profiler.get().pop();
        
        sodiumRestoration.run();
        
        // recover
        beforeLevelRendering = oldBeforeLevelRendering;
        
        client.levelRenderer = oldWorldRenderer;
        client.levelExtractor = oldWorldExtractor;
        client.level = oldWorld;
        client.particleEngine.level = oldParticleWorld;
        client.player.noPhysics = oldNoClip;
        client.hitResult = oldCrosshairTarget;
        client.smartCull = oldSmartCull;
        
        FogRendererContext.swappingManager.popSwapping();
        
        layerRestoration.run();
        
        RenderSystem.isRenderingLevel = oldIsRenderingLevel;
        RenderSystem.getModelViewStack().set(oldModelViewMatrix);
        RenderStates.levelProjectionMatrix = oldLevelProjectionMatrix;
        if (oldLevelProjectionMatrix != null) {
            SodiumInterface.invoker.setProjectionMatrix(gameRenderer, oldLevelProjectionMatrix);
        }
        if (oldProjectionMatrixBuffer != null) {
            RenderSystem.setProjectionMatrix(oldProjectionMatrixBuffer, oldProjectionType);
        }
        if (oldShaderFog != null) {
            RenderSystem.setShaderFog(oldShaderFog);
        }
        if (oldShaderLights != null) {
            RenderSystem.setShaderLights(oldShaderLights);
        }
        if (oldGlobalSettings != null) {
            RenderSystem.setGlobalSettingsUniform(oldGlobalSettings);
        }
        
        IrisInterface.invoker.setPipeline(worldRenderer, irisPipeline);
        
        client.getEntityRenderDispatcher().prepare(oldCamera, client.crosshairPickEntity);
        client.getBlockEntityRenderDispatcher().prepare(oldCamera.position());
    }
    
    /**
     * It inherits everything from the outermost camera except the position and the additional transformations.
     * {@link Camera#update(DeltaTracker)}
     */
    @IPVanillaCopy
    private static void setupCamera(
        Camera camera, WorldRenderInfo worldRenderInfo, RenderTarget renderTarget
    ) {
        Camera originalCamera = RenderStates.originalCamera;
        
        camera.setLevel(worldRenderInfo.world);
        camera.setEntity(originalCamera.entity());
        camera.setPosition(worldRenderInfo.cameraPos);
        
        camera.detached = originalCamera.detached;
        camera.eyeHeight = originalCamera.eyeHeight;
        camera.eyeHeightOld = originalCamera.eyeHeightOld;
        camera.fovModifier = originalCamera.fovModifier;
        camera.oldFovModifier = originalCamera.oldFovModifier;
        camera.fov = originalCamera.fov;
        camera.hudFov = originalCamera.hudFov;
        camera.depthFar = originalCamera.depthFar;
        camera.isPanoramicMode = originalCamera.isPanoramicMode;
        camera.panoramicForwards.set(originalCamera.panoramicForwards);
        
        camera.projection.setupPerspective(
            Camera.PROJECTION_Z_NEAR, camera.depthFar, camera.fov, renderTarget.width, renderTarget.height
        );
        
        Matrix4f viewMatrix = new Matrix4f().rotation(
            originalCamera.rotation().conjugate(new Quaternionf())
        );
        TransformationManager.processTransformation(viewMatrix);
        if (PortalRendering.isRenderingOddNumberOfMirrors()) {
            viewMatrix.scaleLocal(-1, 1, 1);
        }
        
        // the camera rotation can be represented by a quaternion because the view inside mirror is flipped
        viewMatrix.getNormalizedRotation(camera.rotation).conjugate();
        camera.rotation.transform(camera.forwards.set(0, 0, -1));
        camera.rotation.transform(camera.up.set(0, 1, 0));
        camera.rotation.transform(camera.left.set(-1, 0, 0));
        camera.xRot = (float) Math.toDegrees(-Math.asin(Math.clamp(camera.forwards.y, -1, 1)));
        camera.yRot = (float) Math.toDegrees(Math.atan2(-camera.forwards.x, camera.forwards.z));
        
        // the view matrix may contain scale, so don't let the camera calculate it from the rotation
        camera.cachedViewRotMatrix.set(viewMatrix);
        camera.matrixPropertiesDirty = Camera.DIRTY_VIEW_ROT_PROJ;
        
        camera.killFrustum();
        camera.prepareCullFrustum();
        
        camera.fogType = PortalRendering.isRendering() ? FogType.NONE : camera.calculateFogType();
        
        // it interpolates the attributes between ticks. The camera moves discontinuously between views, so disable that
        camera.attributeProbe().reset();
        camera.attributeProbe().tick(worldRenderInfo.world, worldRenderInfo.cameraPos);
        
        camera.initialized = true;
    }
    
    /**
     * {@link GameRenderer#extract(DeltaTracker, boolean)}
     */
    @IPVanillaCopy
    private static void extractRenderState(
        GameRenderState renderState, Camera camera, WorldRenderInfo worldRenderInfo, RenderTarget renderTarget
    ) {
        GameRenderer gameRenderer = client.gameRenderer;
        DeltaTracker deltaTracker = client.getDeltaTracker();
        float worldPartialTicks = deltaTracker.getGameTimeDeltaPartialTick(false);
        
        renderState.shouldRenderLevel = true;
        
        gameRenderer.extractWindow();
        WindowRenderState windowState = renderState.windowRenderState;
        windowState.width = renderTarget.width;
        windowState.height = renderTarget.height;
        
        OptionsRenderState optionsState = renderState.optionsRenderState;
        client.options.extractRenderState(optionsState);
        optionsState.renderDistance = worldRenderInfo.renderDistance;
        // It assumes that the depth in depth texture is only related to the distance.
        // It's not true with a clipping plane.
        optionsState.improvedTransparency = false;
        
        gameRenderer.extractCamera(deltaTracker, worldPartialTicks);
        
        LevelRenderer worldRenderer = client.levelRenderer;
        if (worldRenderer.skyRenderer == null) {
            // vanilla creates it after the extraction, then the sky will be missing in the first frame
            worldRenderer.skyRenderer = new SkyRenderer(
                worldRenderer.textureManager, worldRenderer.atlasManager
            );
        }
        
        LevelExtractor worldExtractor = client.levelExtractor;
        try (Gizmos.TemporaryCollection ignored = worldExtractor.collectPerFrameMainThreadGizmos()) {
            worldExtractor.extract(deltaTracker, camera, worldPartialTicks);
        }
        
        // it's about whether the section that the player is in is rendered
        renderState.levelRenderState.playerCompiledSectionCallback = null;
    }
    
    private static void switchCloudRenderer(
        LevelRenderer worldRenderer, GameRenderState renderState, ResourceKey<Level> dimension
    ) {
        if (renderState.optionsRenderState.cloudStatus == CloudStatus.OFF ||
            ARGB.alpha(renderState.levelRenderState.cloudColor) <= 0
        ) {
            return;
        }
        
        // the old one will be put back by the layer context
        worldRenderer.cloudRenderer = CloudContext.findOrCreateCloudRenderer(
            dimension, WorldRenderInfo.getRenderingDescription()
        );
    }
    
    /**
     * {@link GameRenderer#render()}
     */
    @IPVanillaCopy
    private static void renderExtractedState(GameRenderState renderState) {
        GameRenderer gameRenderer = client.gameRenderer;
        WindowRenderState windowState = renderState.windowRenderState;
        OptionsRenderState optionsState = renderState.optionsRenderState;
        LevelRenderState levelState = renderState.levelRenderState;
        
        gameRenderer.globalSettingsUniform.update(
            windowState.width,
            windowState.height,
            optionsState.glintStrength,
            levelState.gameTime,
            levelState.worldPartialTicks,
            optionsState.menuBackgroundBlurriness,
            levelState.cameraRenderState.pos,
            optionsState.textureFiltering == TextureFilteringMethod.RGSS
        );
        
        gameRenderer.renderLevel();
        client.levelRenderer.blitEntityOutline();
    }
    
    /**
     * It's called in every world rendering, including the outermost one.
     *
     * @param projection The projection matrix that contains the view bobbing. It will be modified.
     */
    public static void processLevelProjection(Matrix4f projection) {
        CameraRenderState cameraState =
            client.gameRenderer.gameRenderState.levelRenderState.cameraRenderState;
        
        if (PortalRendering.isRenderingOddNumberOfMirrors()) {
            // the view bobbing is applied before being flipped
            projection.scaleLocal(-1, 1, 1).scale(-1, 1, 1);
        }
        
        LayerRenderContext layerContext = LayerRenderContext.getCurrent();
        if (layerContext != null) {
            layerContext.setSkyProjection(projection);
        }
        
        FrontClipping.applyInnerClipping(projection, cameraState.viewRotationMatrix, cameraState.pos);
        
        RenderStates.levelProjectionMatrix = new Matrix4f(projection);
        SodiumInterface.invoker.setProjectionMatrix(client.gameRenderer, projection);
        
        Runnable action = beforeLevelRendering;
        if (action != null) {
            beforeLevelRendering = null;
            action.run();
        }
    }
}
