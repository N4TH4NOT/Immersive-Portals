package qouteall.imm_ptl.core.compat.mixin.sodium;

import net.caffeinemc.mods.sodium.client.world.cloned.ChunkRenderContext;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import qouteall.imm_ptl.core.ducks.IEPortalNeighborHolder;
import qouteall.imm_ptl.core.render.lighting.PortalNeighbors;

@Mixin(value = ChunkRenderContext.class, remap = false)
public class MixinSodiumChunkRenderContext implements IEPortalNeighborHolder {
    @Unique
    private @Nullable PortalNeighbors ip_portalNeighbors;
    
    @Override
    public @Nullable PortalNeighbors ip_getPortalNeighbors() {
        return ip_portalNeighbors;
    }
    
    @Override
    public void ip_setPortalNeighbors(@Nullable PortalNeighbors neighbors) {
        ip_portalNeighbors = neighbors;
    }
}
