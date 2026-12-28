package qouteall.imm_ptl.core.mixin.client.render.lighting;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.ducks.IEPortalNeighborHolder;
import qouteall.imm_ptl.core.render.lighting.PortalNeighbors;

@Mixin(RenderRegionCache.class)
public class MixinRenderRegionCache {
    @ModifyReturnValue(method = "createRegion", at = @At("RETURN"))
    private RenderSectionRegion modifyRegion(RenderSectionRegion region, ClientLevel level, long section) {
        ((IEPortalNeighborHolder) region).ip_setPortalNeighbors(
            PortalNeighbors.create(level, SectionPos.of(section))
        );
        return region;
    }
}
