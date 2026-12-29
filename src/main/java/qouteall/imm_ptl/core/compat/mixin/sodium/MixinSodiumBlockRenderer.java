package qouteall.imm_ptl.core.compat.mixin.sodium;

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
}
