package qouteall.imm_ptl.core.mixin.client.render;

import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumInterface;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongLists;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.gizmos.SimpleGizmoCollector;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import qouteall.imm_ptl.core.render.lighting.PortalLighting;
import qouteall.imm_ptl.core.render.lighting.VisibleCut;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.BlockPos;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.IPCGlobal;
import qouteall.imm_ptl.core.ducks.IEEntity;
import qouteall.imm_ptl.core.render.CrossPortalEntityRenderer;
import qouteall.imm_ptl.core.render.ImmPtlSectionUpdateTracker;
import qouteall.imm_ptl.core.render.ImmPtlViewArea;
import qouteall.imm_ptl.core.render.MyGameRenderer;
import qouteall.imm_ptl.core.render.VisibleSectionDiscovery;
import qouteall.imm_ptl.core.render.context_management.RenderStates;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;
import qouteall.imm_ptl.core.teleportation.ClientTeleportationManager;

import java.util.Collection;

@Mixin(LevelExtractor.class)
public abstract class MixinLevelExtractor {
    @Shadow
    @Final
    private LevelRenderer levelRenderer;
    
    @Shadow
    private @Nullable ClientLevel level;
    
    /**
     * Vanilla stores the dirtiness of the sections around the camera.
     * With portals, the sections in other places also need that.
     */
    @Redirect(
        method = "allChanged",
        at = @At(
            value = "NEW",
            target = "(Lnet/minecraft/world/level/LevelHeightAccessor;I)Lnet/minecraft/client/SectionUpdateTracker;"
        )
    )
    private SectionUpdateTracker redirectConstructingSectionUpdateTracker(
        LevelHeightAccessor level, int viewDistance
    ) {
        if (IPCGlobal.useHackedChunkRenderDispatcher) {
            return new ImmPtlSectionUpdateTracker(level, levelRenderer);
        }
        else {
            return new SectionUpdateTracker(level, viewDistance);
        }
    }
    
    //reload other world renderers when the main world renderer is reloaded
    @Inject(method = "allChanged", at = @At("HEAD"))
    private void beforeAllChanged(CallbackInfo ci) {
        PortalLighting.invalidateSeams();
    }
    
    @Inject(method = "allChanged", at = @At("TAIL"))
    private void onReloadFinished(CallbackInfo ci) {
        if (ip_isMainLevelExtractor()) {
            ClientWorldLoader._onWorldRendererReloaded();
        }
    }
    
    @Inject(method = "resetSampler", at = @At("TAIL"))
    private void onResetSampler(CallbackInfo ci) {
        if (ip_isMainLevelExtractor()) {
            for (LevelExtractor extractor : ClientWorldLoader.WORLD_EXTRACTOR_MAP.values()) {
                extractor.shouldResetChunkLayerSampler = true;
            }
        }
    }
    
    @Inject(method = "onResourceManagerReload", at = @At("TAIL"))
    private void onResourcesReloaded(ResourceManager resourceManager, CallbackInfo ci) {
        // vanilla registers only one level extractor as the reload listener,
        // it may not be the one of the current dimension
        for (LevelExtractor extractor : ClientWorldLoader.WORLD_EXTRACTOR_MAP.values()) {
            extractor.shouldResetSkyRenderer = true;
        }
    }
    
    @Unique
    private boolean ip_isMainLevelExtractor() {
        return !WorldRenderInfo.isRendering() &&
            Minecraft.getInstance().levelExtractor == (LevelExtractor) (Object) this;
    }
    
    // when rendering the world inside portal, don't use the vanilla section visibility discovery
    @WrapOperation(
        method = "extract",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;getCapturedFrustum()Lnet/minecraft/client/renderer/culling/Frustum;"
        )
    )
    private Frustum wrapGetCapturedFrustum(Camera instance, Operation<Frustum> original) {
        if (WorldRenderInfo.isRendering() && !SodiumInterface.invoker.isSodiumPresent()) {
            // vanilla does not update the visible sections when having the captured frustum
            return instance.getCullFrustum();
        }
        return original.call(instance);
    }
    
    @WrapOperation(
        method = "extract",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SectionOcclusionGraph;consumeFrustumUpdate()Z"
        )
    )
    private boolean wrapConsumeFrustumUpdate(
        SectionOcclusionGraph instance, Operation<Boolean> original
    ) {
        boolean graphUpdated = original.call(instance);
        boolean overrideEnds = MyGameRenderer.tryEndOverridingVanillaTerrainSetup();
        return graphUpdated || overrideEnds;
    }
    
    // it's before the visible sections being used
    @Inject(
        method = "extract",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getChunkSource()Lnet/minecraft/client/multiplayer/ClientChunkCache;"
        )
    )
    private void onSetupTerrain(
        DeltaTracker deltaTracker, Camera camera, float worldPartialTicks, CallbackInfo ci
    ) {
        if (MyGameRenderer.shouldOverrideVanillaTerrainSetup() &&
            levelRenderer.viewArea() instanceof ImmPtlViewArea immPtlViewArea
        ) {
            Profiler.get().push("ip_terrain_setup");
            VisibleSectionDiscovery.discoverVisibleSections(
                level, immPtlViewArea, camera,
                new Frustum(camera.getCullFrustum()).offsetToFullyIncludeCameraCube(8),
                levelRenderer.visibleSections(),
                levelRenderer.nearbyVisibleSections()
            );
            Profiler.get().pop();
        }
    }
    
    /**
     * The chunk changes are consumed by the {@link SectionOcclusionGraph} of the outermost view.
     */
    @WrapWithCondition(
        method = "extract",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientChunkCache;flipUpdateTrackingSets()V"
        )
    )
    private boolean shouldFlipUpdateTrackingSets(ClientChunkCache instance) {
        return !WorldRenderInfo.isRendering();
    }
    
    @WrapOperation(
        method = "extract",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;expectedChunks()Lit/unimi/dsi/fastutil/longs/LongCollection;"
        )
    )
    private LongCollection wrapGetExpectedChunks(
        LevelRenderer instance, Operation<LongCollection> original
    ) {
        if (WorldRenderInfo.isRendering()) {
            return LongLists.emptyList();
        }
        return original.call(instance);
    }
    
    @WrapOperation(
        method = "extractVisibleEntities",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractEntity(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"
        )
    )
    private EntityRenderState wrapExtractEntity(
        LevelExtractor instance, Entity entity, float partialTicks,
        Operation<EntityRenderState> original
    ) {
        EntityRenderState state = original.call(instance, entity, partialTicks);
        CrossPortalEntityRenderer.onEntityExtracted(entity, state);
        return state;
    }
    
    @Inject(
        method = "extractVisibleEntities",
        at = @At(
            value = "FIELD",
            opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/client/renderer/state/level/LevelRenderState;lastEntityRenderStateCount:I"
        )
    )
    private void onVisibleEntitiesExtracted(
        Camera camera, Frustum frustum, DeltaTracker deltaTracker, LevelRenderState output, CallbackInfo ci
    ) {
        CrossPortalEntityRenderer.extractEntityProjections(output.entityRenderStates);
    }
    
    //avoid rendering suffocating when colliding with portal
    @Inject(method = "getViewBlockingState", at = @At("HEAD"), cancellable = true)
    private static void onGetViewBlockingState(
        LocalPlayer player, Frustum frustum, CallbackInfoReturnable<BlockState> cir
    ) {
        if (WorldRenderInfo.isRendering() ||
            ((IEEntity) player).ip_getCollidingPortal() != null ||
            ClientTeleportationManager.isTeleportingFrequently()
        ) {
            cir.setReturnValue(null);
        }
    }
    
    // the gizmos that are created in ticks belong to the dimension that the player is in
    @WrapWithCondition(
        method = "extractGizmos",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/gizmos/SimpleGizmoCollector;addTemporaryGizmos(Ljava/util/Collection;)V"
        )
    )
    private boolean shouldAddPerTickGizmos(
        SimpleGizmoCollector instance, Collection<SimpleGizmoCollector.GizmoInstance> gizmos
    ) {
        return !WorldRenderInfo.isRendering() ||
            level.dimension() == RenderStates.originalPlayerDimension;
    }
    
    /** If a portal cuts through the block then only a half of it is visible. */
    @ModifyExpressionValue(
        method = "extractBlockOutline",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;"
        )
    )
    private VoxelShape modifyOutlineShape(VoxelShape shape, @Local BlockPos pos) {
        return VisibleCut.clip(level, pos, shape);
    }
}
