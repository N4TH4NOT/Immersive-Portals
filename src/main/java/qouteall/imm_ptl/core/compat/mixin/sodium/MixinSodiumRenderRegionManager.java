package qouteall.imm_ptl.core.compat.mixin.sodium;

import net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.BuilderTaskOutput;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.sodium_compatibility.IESodiumRenderRegion;

import java.util.Collection;

@Mixin(value = RenderRegionManager.class, remap = false)
public class MixinSodiumRenderRegionManager {
    /**
     * The upload changes the mesh data of the sections. Sodium then clears the draw commands of the outermost view.
     * The buffers are not always reallocated, so RenderRegion is not always notified.
     */
    @Inject(
        method = "uploadResults(Lnet/caffeinemc/mods/sodium/client/render/chunk/region/RenderRegion;Ljava/util/Collection;Lnet/caffeinemc/mods/sodium/client/render/chunk/UniformBufferManager;)V",
        at = @At("HEAD")
    )
    private void onUploadResults(
        RenderRegion region, Collection<BuilderTaskOutput> results, UniformBufferManager uniforms, CallbackInfo ci
    ) {
        ((IESodiumRenderRegion) region).ip_clearCachedBatchesOfNestedViews();
    }
}
