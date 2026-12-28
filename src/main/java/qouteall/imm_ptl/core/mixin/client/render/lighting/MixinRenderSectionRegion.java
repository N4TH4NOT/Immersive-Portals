package qouteall.imm_ptl.core.mixin.client.render.lighting;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.ducks.IEPortalNeighborHolder;
import qouteall.imm_ptl.core.render.lighting.PortalLighting;
import qouteall.imm_ptl.core.render.lighting.PortalNeighbors;

@Mixin(RenderSectionRegion.class)
public abstract class MixinRenderSectionRegion implements IEPortalNeighborHolder, BlockAndLightGetter {
    @Shadow
    @Final
    private ClientLevel level;
    
    @Shadow
    @Final
    private LevelLightEngine lightEngine;
    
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
    
    @Override
    public ClientLevel ip_getClientLevel() {
        return level;
    }
    
    @Unique
    private PortalNeighbors.@Nullable Neighbor ip_getNeighbor(BlockPos pos) {
        return ip_portalNeighbors == null ? null : ip_portalNeighbors.get(pos.getX(), pos.getY(), pos.getZ());
    }
    
    @ModifyReturnValue(method = "getBlockState", at = @At("RETURN"))
    private BlockState modifyBlockState(BlockState original, BlockPos pos) {
        PortalNeighbors.Neighbor neighbor = ip_getNeighbor(pos);
        return neighbor == null ? original : neighbor.state();
    }
    
    @ModifyReturnValue(method = "getFluidState", at = @At("RETURN"))
    private FluidState modifyFluidState(FluidState original, BlockPos pos) {
        PortalNeighbors.Neighbor neighbor = ip_getNeighbor(pos);
        return neighbor == null ? original : neighbor.state().getFluidState();
    }
    
    /** It overrides the method of the interface. */
    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        PortalNeighbors.Neighbor neighbor = ip_getNeighbor(pos);
        if (neighbor != null) {
            return layer == LightLayer.SKY ? neighbor.skyLight() : neighbor.blockLight();
        }
        return PortalLighting.combine(level, layer, pos, lightEngine.getLayerListener(layer).getLightValue(pos));
    }
}
