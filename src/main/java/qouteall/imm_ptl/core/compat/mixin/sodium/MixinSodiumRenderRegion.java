package qouteall.imm_ptl.core.compat.mixin.sodium;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.caffeinemc.mods.sodium.client.gpu.device.batch.MultiDrawBatch;
import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.compat.sodium_compatibility.IESodiumRenderRegion;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumNestedView;
import qouteall.q_misc_util.Helper;

import java.util.Map;

/**
 * With ImmPtl, the world rendering process is as follows:
 * 1. render solid things
 * 2. render portals recursively
 * 3. render translucent things
 * When rendering the world in portal (to-same-world portal), it would change the {@link ChunkRenderList}
 * and the {@link MultiDrawBatch}, which makes the upcoming translucent block rendering in the outer world break.
 * So use separate ones for each portal rendering layer.
 */
@Mixin(value = RenderRegion.class, remap = false)
public abstract class MixinSodiumRenderRegion implements IESodiumRenderRegion {
    @Shadow
    public abstract void clearAllCachedBatches();
    
    @Unique
    private @Nullable ObjectArrayList<ChunkRenderList> ip_renderListsOfNestedViews = null;
    
    @Unique
    private @Nullable ObjectArrayList<Map<TerrainRenderPass, MultiDrawBatch>> ip_cachedBatchesOfNestedViews = null;
    
    @Inject(method = "getRenderList", at = @At("HEAD"), cancellable = true)
    private void onGetRenderList(CallbackInfoReturnable<ChunkRenderList> cir) {
        int layer = SodiumNestedView.getLayer();
        if (layer == 0) {
            return;
        }
        
        if (ip_renderListsOfNestedViews == null) {
            ip_renderListsOfNestedViews = new ObjectArrayList<>();
        }
        cir.setReturnValue(Helper.arrayListComputeIfAbsent(
            ip_renderListsOfNestedViews, layer - 1,
            () -> new ChunkRenderList((RenderRegion) (Object) this)
        ));
    }
    
    @Inject(method = "getCachedBatch", at = @At("HEAD"), cancellable = true)
    private void onGetCachedBatch(TerrainRenderPass pass, CallbackInfoReturnable<MultiDrawBatch> cir) {
        int layer = SodiumNestedView.getLayer();
        if (layer == 0) {
            return;
        }
        
        if (ip_cachedBatchesOfNestedViews == null) {
            ip_cachedBatchesOfNestedViews = new ObjectArrayList<>();
        }
        Map<TerrainRenderPass, MultiDrawBatch> batches = Helper.arrayListComputeIfAbsent(
            ip_cachedBatchesOfNestedViews, layer - 1, Reference2ReferenceOpenHashMap::new
        );
        // the same capacity as Sodium
        cir.setReturnValue(batches.computeIfAbsent(
            pass, k -> MultiDrawBatch.newBatch(ModelQuadFacing.COUNT * RenderRegion.REGION_SIZE + 1)
        ));
    }
    
    // Don't inject into clearAllCachedBatches and clearCachedBatchFor because Iris does not call them in this case
    @Inject(
        method = {"onGeometryBufferChange", "onGeometrySegmentChange", "update"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/region/RenderRegion;clearAllCachedBatches()V"
        )
    )
    private void onGeometryChanged(CallbackInfo ci) {
        ip_clearCachedBatchesOfNestedViews();
    }
    
    @Override
    public void ip_clearCachedBatchesOfNestedViews() {
        if (ip_cachedBatchesOfNestedViews != null) {
            for (Map<TerrainRenderPass, MultiDrawBatch> batches : ip_cachedBatchesOfNestedViews) {
                ip_clearBatches(batches);
            }
        }
    }
    
    @Inject(
        method = {"onIndexBufferChange", "onIndexSegmentChange"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/region/RenderRegion;clearCachedBatchFor(Lnet/caffeinemc/mods/sodium/client/render/chunk/terrain/TerrainRenderPass;)V"
        )
    )
    private void onIndexChanged(CallbackInfo ci) {
        if (ip_cachedBatchesOfNestedViews != null) {
            for (Map<TerrainRenderPass, MultiDrawBatch> batches : ip_cachedBatchesOfNestedViews) {
                MultiDrawBatch batch =
                    batches == null ? null : batches.get(DefaultTerrainRenderPasses.TRANSLUCENT);
                if (batch != null) {
                    batch.clear();
                }
            }
        }
    }
    
    @Inject(method = "delete", at = @At("RETURN"))
    private void onDelete(CallbackInfo ci) {
        if (ip_cachedBatchesOfNestedViews != null) {
            for (Map<TerrainRenderPass, MultiDrawBatch> batches : ip_cachedBatchesOfNestedViews) {
                if (batches != null) {
                    batches.values().forEach(MultiDrawBatch::delete);
                }
            }
            ip_cachedBatchesOfNestedViews = null;
        }
    }
    
    // the visible sections of the current view changed
    @Override
    public void ip_clearCachedBatchesOfCurrentView() {
        int layer = SodiumNestedView.getLayer();
        if (layer == 0) {
            clearAllCachedBatches();
        }
        else if (ip_cachedBatchesOfNestedViews != null && ip_cachedBatchesOfNestedViews.size() >= layer) {
            ip_clearBatches(ip_cachedBatchesOfNestedViews.get(layer - 1));
        }
    }
    
    @Unique
    private static void ip_clearBatches(@Nullable Map<TerrainRenderPass, MultiDrawBatch> batches) {
        if (batches != null) {
            batches.values().forEach(MultiDrawBatch::clear);
        }
    }
}
