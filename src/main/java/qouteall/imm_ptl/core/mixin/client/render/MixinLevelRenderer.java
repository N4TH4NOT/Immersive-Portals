package qouteall.imm_ptl.core.mixin.client.render;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.client.PrioritizeChunkUpdates;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.SubmitNodeCollector;
import qouteall.imm_ptl.core.render.lighting.PortalLighting;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.WorldBorderRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.chunk.CompiledSectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import qouteall.imm_ptl.core.render.TerrainBufferSize;
import net.minecraft.TracingExecutor;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ChunkLoadingRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.SectionUpdateRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Util;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import qouteall.imm_ptl.core.render.lighting.VisibleCut;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.compat.iris_compatibility.IrisInterface;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumInterface;
import qouteall.imm_ptl.core.ducks.IESectionOcclusionGraph;
import qouteall.imm_ptl.core.ducks.IEWorldRenderer;
import qouteall.imm_ptl.core.miscellaneous.IPVanillaCopy;
import qouteall.imm_ptl.core.render.CrossPortalEntityRenderer;
import qouteall.imm_ptl.core.render.DeferredSectionUpdate;
import qouteall.imm_ptl.core.render.ForceMainThreadRebuild;
import qouteall.imm_ptl.core.render.ImmPtlViewArea;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;

import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Consumer;
import java.util.function.Supplier;

@SuppressWarnings("JavadocReference")
@Mixin(value = LevelRenderer.class)
public abstract class MixinLevelRenderer implements IEWorldRenderer {
    
    @Shadow
    private @Nullable ViewArea viewArea;
    
    @Shadow
    private @Nullable SectionRenderDispatcher sectionRenderDispatcher;
    
    @Shadow
    private LevelRenderState levelRenderState;
    
    @Shadow
    private OptionsRenderState optionsRenderState;
    
    @Shadow
    private LevelTargetBundle targets;
    
    @Shadow
    private WorldBorderRenderer worldBorderRenderer;
    
    @Shadow
    @Final
    private SectionOcclusionGraph sectionOcclusionGraph;
    
    @Shadow
    private boolean currentFrameRendersEntityOutline;
    
    /** The shader of the lines contains the factor 255 / 256. */
    @Unique
    private static final float IP_OUTLINE_SCALE = 256 / 255F * (1 - 1 / 1024F);
    
    @Unique
    private static final float IP_CRACKS_SCALE = 1 - 1 / 2048F;
    
    @Shadow
    protected abstract void scheduleTranslucentSectionResort(Vec3 cameraPos);
    
    @Shadow
    protected abstract void repositionCamera(CameraRenderState camera);
    
    @Shadow
    protected abstract void compileSections(CameraRenderState camera);
    
    @Shadow
    protected abstract void finalizeGizmoCollection();
    
    @Unique
    private @Nullable Consumer<RenderPass> ip_delayedTransparencyRendering = null;
    
    // the key is the section position
    @Unique
    private final Long2ObjectLinkedOpenHashMap<DeferredSectionUpdate> ip_deferredSectionUpdates =
        new Long2ObjectLinkedOpenHashMap<>();
    
    @Unique
    private int ip_lastTranslucentSortFrameIndex = -1;
    
    @Inject(method = "<init>", at = @At("RETURN"))
    private void onInit(CallbackInfo ci) {
        ((IESectionOcclusionGraph) sectionOcclusionGraph).ip_setOwner((LevelRenderer) (Object) this);
    }
    
    /**
     * The portals are rendered after the solid things and before the translucent things.
     * They are vanilla rendered in the same render pass.
     * Rendering the world inside portal requires ending the render pass.
     */
    @WrapOperation(
        method = "lambda$addMainPass$0",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;executeClassicTransparency(Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender$ImprovedFogTextures;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;Lcom/mojang/renderpearl/api/commands/RenderPass;Z)V"
        )
    )
    private void wrapExecuteClassicTransparency(
        LevelRenderer instance,
        ChunkSectionsToRender chunkSectionsToRender,
        ChunkSectionsToRender.ImprovedFogTextures improvedFogTextures,
        FeatureRenderDispatcher.PreparedFrame featureFrame,
        RenderPass renderPass, boolean hasWaterMask,
        Operation<Void> original
    ) {
        if (IPCGlobal.renderer.hasPortalToRender()) {
            ip_delayedTransparencyRendering = newRenderPass -> original.call(
                instance, chunkSectionsToRender, improvedFogTextures, featureFrame,
                newRenderPass, hasWaterMask
            );
        }
        else {
            original.call(
                instance, chunkSectionsToRender, improvedFogTextures, featureFrame,
                renderPass, hasWaterMask
            );
        }
    }
    
    @Inject(
        method = "lambda$addMainPass$0",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;executeOutline(Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;)V"
        )
    )
    private void onMainRenderPassEnded(
        GpuBufferSlice fogBuffer, FeatureRenderDispatcher.PreparedFrame featureFrame,
        boolean useImprovedTransparency, ChunkSectionsToRender chunkSectionsToRender,
        boolean hasAlwaysOnTopGizmos, boolean consistentDepthRequired,
        CallbackInfo ci
    ) {
        Consumer<RenderPass> transparencyRendering = ip_delayedTransparencyRendering;
        if (transparencyRendering == null) {
            return;
        }
        
        // the world inside portal may be rendered using the same level renderer
        ip_delayedTransparencyRendering = null;
        
        ip_renderPortals();
        
        RenderSystem.setShaderFog(fogBuffer);
        RenderTarget mainTarget = targets.main.get();
        try (
            RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Translucent",
                RenderPassLayouts.COLOR_DEPTH,
                mainTarget.getColorTextureView(), Optional.empty(),
                mainTarget.getDepthTextureView(), OptionalDouble.empty()
            )
        ) {
            RenderSystem.bindDefaultUniforms(renderPass);
            renderPass.setUniform(
                "WaterMaskSampler",
                targets.waterMask.get().getColorTextureView(),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)
            );
            transparencyRendering.accept(renderPass);
        }
    }
    
    @Inject(
        method = "lambda$addMainPass$0",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;executeOit(Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;Z)V"
        )
    )
    private void onBeforeImprovedTransparency(
        GpuBufferSlice fogBuffer, FeatureRenderDispatcher.PreparedFrame featureFrame,
        boolean useImprovedTransparency, ChunkSectionsToRender chunkSectionsToRender,
        boolean hasAlwaysOnTopGizmos, boolean consistentDepthRequired,
        CallbackInfo ci
    ) {
        ip_renderPortals();
        
        RenderSystem.setShaderFog(fogBuffer);
    }
    
    @Unique
    private void ip_renderPortals() {
        IPCGlobal.renderer.onBeforeTranslucentRendering(
            new Matrix4f(levelRenderState.cameraRenderState.viewRotationMatrix)
        );
    }
    
    @WrapOperation(
        method = "lambda$addMainPass$0",
        at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/renderpearl/api/commands/RenderPass;"
        )
    )
    private RenderPass wrapCreateMainRenderPass(
        CommandEncoder instance, Supplier<String> label, RenderPassLayout layout,
        GpuTextureView colorTexture, Optional<Vector4fc> clearColor,
        GpuTextureView depthTexture, OptionalDouble clearDepth,
        Operation<RenderPass> original
    ) {
        if (PortalRendering.isRendering()) {
            // the depth outside the portal area was set in ViewAreaRenderer.prepareInnerView
            clearDepth = OptionalDouble.empty();
            
            if (PortalRendering.getRenderingPortal().isFuseView()) {
                // the color of the outer view was copied
                clearColor = Optional.empty();
            }
        }
        else if (ip_shouldSkipSky()) {
            // make the area without anything transparent
            clearColor = clearColor.map(c -> new Vector4f(c.x(), c.y(), c.z(), 0));
        }
        
        return original.call(
            instance, label, layout, colorTexture, clearColor, depthTexture, clearDepth
        );
    }
    
    @Inject(method = "shouldRenderSky", at = @At("HEAD"), cancellable = true)
    private void onShouldRenderSky(CallbackInfoReturnable<Boolean> cir) {
        if (ip_shouldSkipSky()) {
            cir.setReturnValue(false);
        }
    }
    
    @Unique
    private static boolean ip_shouldSkipSky() {
        return WorldRenderInfo.isRendering()
            && !WorldRenderInfo.getTopRenderInfo().doRenderSky
            // skip sky rendering (except for iris)
            && !IrisInterface.invoker.isShaders();
    }
    
    /**
     * The shader moves the lines towards the camera, so that they are in front of the block.
     * If the block touches the portal then they would be in front of the portal and would be clipped.
     */
    @WrapMethod(method = "submitBlockOutline")
    private void wrapSubmitBlockOutline(
        PoseStack poseStack, SubmitNodeCollector output, LevelRenderState levelRenderState, Operation<Void> original
    ) {
        ip_submitScaled(
            IP_OUTLINE_SCALE, poseStack, () -> original.call(poseStack, output, levelRenderState)
        );
    }
    
    /** The cracks should be in front of the blocks that are drawn over the terrain, see {@link PortalLighting#submitSeam}. */
    @WrapMethod(method = "submitBlockDestroyAnimation")
    private void wrapSubmitBlockDestroyAnimation(
        PoseStack poseStack, SubmitNodeCollector output, LevelRenderState levelRenderState, Operation<Void> original
    ) {
        ip_submitScaled(
            IP_CRACKS_SCALE, poseStack, () -> original.call(poseStack, output, levelRenderState)
        );
    }
    
    @WrapOperation(
        method = "submitBlockDestroyAnimation",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/block/BlockStateModelSet;get(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;"
        )
    )
    private BlockStateModel wrapGetBreakingModel(
        BlockStateModelSet instance, BlockState state, Operation<BlockStateModel> original, @Local BlockPos pos
    ) {
        return VisibleCut.clip(Minecraft.getInstance().level, pos, original.call(instance, state));
    }
    
    /** The camera is at the origin, so it only changes the depth. */
    @Unique
    private static void ip_submitScaled(float scale, PoseStack poseStack, Runnable submit) {
        if (!PortalRendering.isRendering()) {
            submit.run();
            return;
        }
        poseStack.pushPose();
        poseStack.scale(scale, scale, scale);
        submit.run();
        poseStack.popPose();
    }
    
    @Inject(method = "submitFeatures", at = @At("HEAD"))
    private void onSubmitFeatures(
        LevelRenderState levelRenderState, SubmitNodeCollector output, boolean renderOutline, CallbackInfo ci
    ) {
        if (PortalRendering.isRendering()) {
            PortalLighting.submitSeam(
                PortalRendering.getRenderingPortal(), levelRenderState.cameraRenderState.pos, output
            );
        }
    }
    
    @WrapOperation(
        method = "submitEntities",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;submit(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lnet/minecraft/client/renderer/state/level/CameraRenderState;DDDLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;)V"
        )
    )
    private void wrapSubmitEntity(
        EntityRenderDispatcher instance, EntityRenderState state, CameraRenderState cameraState,
        double x, double y, double z, PoseStack poseStack, SubmitNodeCollector output,
        Operation<Void> original
    ) {
        CrossPortalEntityRenderer.submitEntity(
            state, cameraState, poseStack, output,
            () -> original.call(instance, state, cameraState, x, y, z, poseStack, output)
        );
    }
    
    // the view area should not follow the camera of portal rendering
    @Inject(method = "repositionCamera", at = @At("HEAD"), cancellable = true)
    private void onRepositionCamera(CameraRenderState camera, CallbackInfo ci) {
        if (WorldRenderInfo.isRendering()) {
            // the world border renderer is shared between the views of the same portal layer
            worldBorderRenderer.invalidate();
            
            if (Minecraft.getInstance().level.dimension() != RenderStates.originalPlayerDimension) {
                // the camera position is used for determining the priority of section compiling
                sectionRenderDispatcher.setCameraPosition(camera.pos);
            }
            
            ci.cancel();
        }
    }
    
    /**
     * Section compiling may upload vertices and free the old vertices,
     * but the outer view that was not yet fully rendered may use the vertices.
     * So don't do that when rendering the world inside portal.
     */
    @Inject(method = "compileSections", at = @At("HEAD"), cancellable = true)
    private void onCompileSections(CameraRenderState camera, CallbackInfo ci) {
        if (WorldRenderInfo.isRendering()) {
            for (SectionUpdateRenderState update : levelRenderState.sectionUpdateRenderStates) {
                ip_deferredSectionUpdates.put(
                    update.sectionNode(), new DeferredSectionUpdate(update, camera.blockPos)
                );
            }
            
            // avoid messing up the translucent sort of the outermost view
            // when a dimension is rendered multiple times, only do translucent sort for the first view
            if (Minecraft.getInstance().level.dimension() != RenderStates.originalPlayerDimension &&
                ip_lastTranslucentSortFrameIndex != RenderStates.frameIndex
            ) {
                ip_lastTranslucentSortFrameIndex = RenderStates.frameIndex;
                scheduleTranslucentSectionResort(camera.pos);
            }
            
            ci.cancel();
        }
        else {
            if (viewArea instanceof ImmPtlViewArea immPtlViewArea) {
                levelRenderState.sectionUpdateRenderStates.removeIf(
                    update -> immPtlViewArea.rawGet(update.sectionNode()) == null
                );
            }
            
            ip_compileDeferredSections();
        }
    }
    
    // When the camera moves far away, the visible sections were determined around the old position
    // but the view area is already repositioned
    @WrapOperation(
        method = "compileSections",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ViewArea;getRenderSection(J)Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;"
        )
    )
    private SectionRenderDispatcher.RenderSection wrapGetRenderSection(
        ViewArea instance, long sectionNode, Operation<SectionRenderDispatcher.RenderSection> original
    ) {
        if (instance instanceof ImmPtlViewArea immPtlViewArea) {
            return immPtlViewArea.rawGet(sectionNode);
        }
        return original.call(instance, sectionNode);
    }
    
    @Override
    public void ip_deferSectionUpdate(DeferredSectionUpdate update) {
        ip_deferredSectionUpdates.put(update.update().sectionNode(), update);
    }
    
    /**
     * {@link LevelRenderer#compileSections(CameraRenderState)}
     */
    @IPVanillaCopy
    @Override
    public void ip_compileDeferredSections() {
        if (ip_deferredSectionUpdates.isEmpty()) {
            return;
        }
        
        if (viewArea instanceof ImmPtlViewArea immPtlViewArea) {
            Profiler.get().push("ip_compile_deferred_sections");
            
            PrioritizeChunkUpdates priority =
                Minecraft.getInstance().options.prioritizeChunkUpdates().get();
            
            for (DeferredSectionUpdate deferred : ip_deferredSectionUpdates.values()) {
                SectionUpdateRenderState update = deferred.update();
                
                // the section may be out of the range of the outermost view
                SectionRenderDispatcher.RenderSection section =
                    immPtlViewArea.rawGet(update.sectionNode());
                if (section == null) {
                    continue;
                }
                
                boolean isNearby = deferred.cameraBlockPos() != null && SectionPos.of(update.sectionNode()).center()
                    .distSqr(deferred.cameraBlockPos()) < 768.0;
                
                boolean rebuildSync = ForceMainThreadRebuild.isCurrentFrameForceMainThreadRebuild() ||
                    switch (priority) {
                        case NONE -> false;
                        case PLAYER_AFFECTED -> update.playerChanged();
                        case NEARBY -> isNearby || update.playerChanged();
                    };
                
                if (rebuildSync) {
                    section.compileSync(update.region());
                }
                else {
                    section.compileAsync(update.region());
                }
            }
            
            Profiler.get().pop();
        }
        
        ip_deferredSectionUpdates.clear();
    }
    
    /**
     * {@link LevelRenderer#render}
     */
    @IPVanillaCopy
    @Override
    public void ip_updateWithoutRendering() {
        CameraRenderState cameraState = levelRenderState.cameraRenderState;
        
        currentFrameRendersEntityOutline = false;
        
        repositionCamera(cameraState);
        finalizeGizmoCollection();
        compileSections(cameraState);
        
        sectionRenderDispatcher.lock();
        try {
            sectionRenderDispatcher.uploadTerrainBuffersToGpu();
        }
        finally {
            sectionRenderDispatcher.unlock();
        }
        
        sectionOcclusionGraph.update(
            cameraState, optionsRenderState.fov, levelRenderState.chunkLoadingRenderState
        );
        
        // it cannot know whether the section is visible, so don't let the player wait
        if (levelRenderState.playerCompiledSectionCallback != null) {
            levelRenderState.playerCompiledSectionCallback.run();
        }
        
        // these should be done in the next rendering
        LevelExtractor levelExtractor = Minecraft.getInstance().levelExtractor;
        levelExtractor.shouldResetSkyRenderer |= levelRenderState.shouldResetSkyRenderer;
        levelExtractor.shouldResetChunkLayerSampler |= levelRenderState.shouldResetChunkLayerSampler;
    }
    
    @ModifyVariable(
        method = "compileSections",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ViewArea;getRenderSection(J)Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;"
        ),
        ordinal = 1
    )
    private boolean modifyRebuildSync(boolean rebuildSync) {
        return rebuildSync || ForceMainThreadRebuild.isCurrentFrameForceMainThreadRebuild();
    }
    
    @WrapWithCondition(
        method = "render",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher;uploadTerrainBuffersToGpu()V"
        )
    )
    private boolean shouldUploadTerrainBuffers(SectionRenderDispatcher instance) {
        return !WorldRenderInfo.isRendering();
    }
    
    // the views inside portals don't use the vanilla section visibility discovery
    @WrapWithCondition(
        method = "render",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SectionOcclusionGraph;update(Lnet/minecraft/client/renderer/state/level/CameraRenderState;ILnet/minecraft/client/renderer/state/level/ChunkLoadingRenderState;)V"
        )
    )
    private boolean shouldUpdateSectionOcclusionGraph(
        SectionOcclusionGraph instance, CameraRenderState cameraState, int fov,
        ChunkLoadingRenderState chunkLoadingRenderState
    ) {
        return !WorldRenderInfo.isRendering();
    }
    
    @WrapOperation(
        method = "invalidateCompiledGeometry",
        at = @At(
            value = "NEW",
            target = "(Lnet/minecraft/TracingExecutor;Lnet/minecraft/client/renderer/RenderBuffers;Lnet/minecraft/client/renderer/chunk/SectionCompiler;Ljava/util/function/Consumer;)Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher;"
        )
    )
    private SectionRenderDispatcher wrapConstructingSectionRenderDispatcher(
        TracingExecutor executor, RenderBuffers renderBuffers, SectionCompiler sectionCompiler,
        Consumer<SectionRenderDispatcher.RenderSection> onSectionMeshUpdate,
        Operation<SectionRenderDispatcher> original,
        @Local(argsOnly = true) ClientLevel level
    ) {
        // the current level of the client is switched when it's rendering a portal, but not the level of the player
        LocalPlayer player = Minecraft.getInstance().player;
        return TerrainBufferSize.withRemoteDimension(
            player != null && player.level() != level,
            () -> original.call(executor, renderBuffers, sectionCompiler, onSectionMeshUpdate)
        );
    }
    
    @Redirect(
        method = "invalidateCompiledGeometry",
        at = @At(
            value = "NEW",
            target = "(Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher;IIIIILnet/minecraft/client/renderer/SectionOcclusionGraph;)Lnet/minecraft/client/renderer/ViewArea;"
        )
    )
    private ViewArea redirectConstructingViewArea(
        SectionRenderDispatcher sectionRenderDispatcher,
        int minY, int maxY, int minSectionY, int maxSectionY, int viewDistance,
        SectionOcclusionGraph sectionOcclusionGraph
    ) {
        if (IPCGlobal.useHackedChunkRenderDispatcher) {
            return new ImmPtlViewArea(
                sectionRenderDispatcher,
                minY, maxY, minSectionY, maxSectionY, viewDistance,
                sectionOcclusionGraph
            );
        }
        else {
            return new ViewArea(
                sectionRenderDispatcher,
                minY, maxY, minSectionY, maxSectionY, viewDistance,
                sectionOcclusionGraph
            );
        }
    }
    
    /**
     * when rendering portal, it won't call {@link ViewArea#repositionCamera(SectionPos)}
     * So {@link ViewArea#getRenderSectionAt} will return incorrect result
     */
    @Inject(
        method = "isSectionCompiledAndVisible",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onIsSectionCompiledAndVisible(
        BlockPos blockPos, long chunkFadeDuration, CallbackInfoReturnable<Boolean> cir
    ) {
        if (WorldRenderInfo.isRendering()) {
            if (!SodiumInterface.invoker.isSodiumPresent()) {
                if (viewArea instanceof ImmPtlViewArea immPtlViewArea) {
                    cir.setReturnValue(
                        ip_isSectionCompiledAndVisible(immPtlViewArea, blockPos, chunkFadeDuration)
                    );
                }
            }
        }
    }
    
    @IPVanillaCopy
    @Unique
    private static boolean ip_isSectionCompiledAndVisible(
        ImmPtlViewArea immPtlViewArea, BlockPos blockPos, long chunkFadeDuration
    ) {
        SectionRenderDispatcher.RenderSection section =
            immPtlViewArea.rawGet(SectionPos.asLong(blockPos));
        
        return section != null
            && section.sectionMesh.get() != CompiledSectionMesh.UNCOMPILED
            && section.getVisibility(Util.getMillis(), chunkFadeDuration) >= 0.3F;
    }
}
