package qouteall.imm_ptl.core.compat.mixin.sodium;

import qouteall.imm_ptl.core.render.PortalArrival;
import net.minecraft.client.multiplayer.ClientLevel;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.BuilderTaskOutput;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.estimation.LimitedResourceBudget;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.estimation.UploadResourceBudget;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkBuilder;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkJobCollector;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkJobResult;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.DeferredTaskList;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.SortedRenderLists;
import net.caffeinemc.mods.sodium.client.render.chunk.occlusion.CullType;
import net.caffeinemc.mods.sodium.client.render.chunk.occlusion.SectionTree;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegionManager;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import net.caffeinemc.mods.sodium.client.util.FogParameters;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.sodium_compatibility.IESodiumRenderSectionManager;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumNestedView;

import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;

@Mixin(value = RenderSectionManager.class, remap = false)
public abstract class MixinSodiumRenderSectionManager implements IESodiumRenderSectionManager {
    @Shadow
    @Final
    private ClientLevel level;
    
    @Shadow
    private SortedRenderLists renderLists;
    
    @Shadow
    private DeferredTaskList taskLists;
    
    @Shadow
    private SectionTree renderTree;
    
    @Shadow
    @Final
    private Map<CullType, SectionTree> cullResults;
    
    @Shadow
    @Final
    private ChunkRenderer chunkRenderer;
    
    @Shadow
    @Final
    private ChunkBuilder builder;
    
    @Shadow
    @Final
    public RenderRegionManager regions;
    
    @Shadow
    @Final
    private ConcurrentLinkedDeque<ChunkJobResult<? extends BuilderTaskOutput>> buildResults;
    
    @Shadow
    private long averageFrameDuration;
    
    @Shadow
    private int frame;
    
    @Shadow
    private boolean needsRenderListUpdate;
    
    @Shadow
    private boolean needsGraphUpdate;
    
    @Shadow
    protected abstract void renderOutOfGraph(Viewport viewport, FogParameters fogParameters);
    
    @Shadow
    protected abstract void consumeCullTaskResults(boolean waitForCompletion);
    
    @Shadow
    protected abstract void submitDeferredSectionTasks(
        ChunkJobCollector collector, UploadResourceBudget uploadBudget
    );
    
    @Override
    public SodiumNestedView.SectionManagerState ip_getState() {
        return new SodiumNestedView.SectionManagerState(
            renderLists, renderTree, taskLists,
            chunkRenderer instanceof IESodiumDefaultChunkRenderer r ? r.ip_getShouldDraw().clone() : null
        );
    }
    
    @Override
    public void ip_setState(SodiumNestedView.SectionManagerState state) {
        renderLists = state.renderLists();
        renderTree = state.renderTree();
        taskLists = state.taskLists();
        if (state.shouldDraw() != null && chunkRenderer instanceof IESodiumDefaultChunkRenderer r) {
            System.arraycopy(state.shouldDraw(), 0, r.ip_getShouldDraw(), 0, state.shouldDraw().length);
        }
    }
    
    @Override
    public void ip_discardVisibilityInfo() {
        cullResults.clear();
        needsGraphUpdate = true;
        needsRenderListUpdate = true;
    }
    
    // Find the visible sections of the view inside portal.
    // It's before submitting the building tasks, so the sections that are not yet built get built.
    @Inject(method = "prepareRenderTrees", at = @At("HEAD"), cancellable = true)
    private void onPrepareRenderTrees(
        Viewport viewport, FogParameters fogParameters, boolean useOcclusionCulling, CallbackInfo ci
    ) {
        SodiumNestedView nestedView = SodiumNestedView.getCurrent();
        if (nestedView == null) {
            return;
        }
        
        if (!nestedView.isWorldRendererShared) {
            // the player may have left this dimension before the culling task finishes
            consumeCullTaskResults(false);
        }
        
        renderOutOfGraph(viewport, fogParameters);
        ci.cancel();
    }
    
    // the result was already determined in prepareRenderTrees
    @Inject(method = "finalizeRenderLists", at = @At("HEAD"), cancellable = true)
    private void onFinalizeRenderLists(CallbackInfo ci) {
        if (SodiumNestedView.getCurrent() != null) {
            ci.cancel();
        }
    }
    
    @ModifyReturnValue(
        method = {"getSearchDistance", "getSearchDistanceForCullType"},
        at = @At("RETURN")
    )
    private float modifySearchDistance(float original) {
        SodiumNestedView nestedView = SodiumNestedView.getCurrent();
        return nestedView == null ? original : Math.min(original, nestedView.renderDistance * 16.0f);
    }
    
    @Inject(method = "updateChunks", at = @At("HEAD"), cancellable = true)
    private void onUpdateChunks(Viewport viewport, boolean updateImmediately, CallbackInfo ci) {
        SodiumNestedView nestedView = SodiumNestedView.getCurrent();
        if (nestedView == null || !nestedView.isWorldRendererShared) {
            return;
        }
        
        // only submit the tasks. The outer view will process the results in the next frame
        submitDeferredSectionTasks(
            new ChunkJobCollector(builder.getTotalRemainingDuration(averageFrameDuration), buildResults::add),
            new LimitedResourceBudget(
                Math.max(averageFrameDuration / 3, 10_000_000L),
                regions.getStagingBuffer().getUploadSizeLimit(averageFrameDuration)
            )
        );
        ci.cancel();
    }
    
    @Inject(method = "processChunkBuilds", at = @At("HEAD"), cancellable = true)
    private void onProcessChunkBuilds(Viewport viewport, UniformBufferManager uniforms, CallbackInfo ci) {
        SodiumNestedView nestedView = SodiumNestedView.getCurrent();
        if (nestedView != null && nestedView.isWorldRendererShared) {
            ci.cancel();
        }
    }
    
    /** The request stays in the section. The section gets found again after updating the graph. */
    @Inject(
        method = "submitSectionTask(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/executor/ChunkJobCollector;Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSection;ILnet/caffeinemc/mods/sodium/client/render/chunk/compile/estimation/UploadResourceBudget;Z)V",
        at = @At("HEAD"), cancellable = true
    )
    private void onSubmitSectionTask(
        ChunkJobCollector collector, RenderSection section, int type, UploadResourceBudget uploadBudget,
        boolean blocking, CallbackInfo ci
    ) {
        if (!section.isBuilt() && PortalArrival.isHeldBack(level, section.getPosition().asLong())) {
            ci.cancel();
        }
    }
    
    /**
     * Sodium ignores the request if the section is not built yet. But if it's being built,
     * then it uses the data from before the change, for example without the light that comes through a portal.
     */
    @ModifyExpressionValue(
        method = "scheduleRebuild",
        at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSection;isBuilt()Z")
    )
    private boolean modifyIsBuilt(boolean isBuilt, @Local RenderSection section) {
        return isBuilt || section.getPendingUpdate() == 0;
    }
}
