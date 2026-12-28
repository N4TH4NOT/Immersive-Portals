package qouteall.imm_ptl.core.compat.mixin.sodium;

import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import qouteall.imm_ptl.core.compat.sodium_compatibility.IESodiumRenderRegion;

@Mixin(value = ChunkRenderList.class, remap = false)
public class MixinSodiumChunkRenderList {
    @Redirect(
        method = "prepareForRender",
        at = @At(
            value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/region/RenderRegion;clearAllCachedBatches()V"
        )
    )
    private void redirectClearAllCachedBatches(RenderRegion instance) {
        ((IESodiumRenderRegion) instance).ip_clearCachedBatchesOfCurrentView();
    }
}
