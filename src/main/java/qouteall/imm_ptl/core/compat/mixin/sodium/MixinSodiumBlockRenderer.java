package qouteall.imm_ptl.core.compat.mixin.sodium;

import com.llamalad7.mixinextras.sugar.Local;
import net.caffeinemc.mods.sodium.client.render.model.MutableQuadViewImpl;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumFaceDirection;
import net.caffeinemc.mods.sodium.client.model.light.LightMode;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.caffeinemc.mods.sodium.client.render.model.AbstractBlockRenderContext;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import qouteall.imm_ptl.core.ducks.IEPortalNeighborHolder;
import qouteall.imm_ptl.core.ducks.IESodiumBlockRenderer;
import qouteall.imm_ptl.core.render.lighting.PortalNeighbors;

@Mixin(value = BlockRenderer.class, remap = false)
public abstract class MixinSodiumBlockRenderer extends AbstractBlockRenderContext implements IESodiumBlockRenderer {
    @Override
    public @Nullable PortalNeighbors ip_getPortalNeighbors() {
        return IEPortalNeighborHolder.get(slice);
    }
    
    @Override
    public void ip_beginPart() {
        // it remembers the shading of the last block
        ((IESodiumSmoothLightPipeline) lighters.getLighter(LightMode.SMOOTH)).ip_setCachedPos(Long.MIN_VALUE);
    }
    
    /** {@link SodiumFaceDirection} */
    @ModifyArg(
        method = "bufferQuad",
        at = @At(
            value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/builder/ChunkMeshBufferBuilder;push([Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;I)V"
        ),
        index = 1
    )
    private int modifyMaterialBits(int materialBits, @Local(argsOnly = true) MutableQuadViewImpl quad) {
        return quad.shadeDirectionOverride() == null ? materialBits : materialBits | SodiumFaceDirection.NOT_SHADED;
    }
}
