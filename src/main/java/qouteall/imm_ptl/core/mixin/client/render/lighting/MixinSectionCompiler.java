package qouteall.imm_ptl.core.mixin.client.render.lighting;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.ducks.IEPortalNeighborHolder;
import qouteall.imm_ptl.core.render.lighting.PortalNeighbors;

@Mixin(SectionCompiler.class)
public class MixinSectionCompiler {
    @WrapOperation(
        method = "compile",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/chunk/RenderSectionRegion;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"
        )
    )
    private BlockState wrapGetBlockState(RenderSectionRegion region, BlockPos pos, Operation<BlockState> original) {
        PortalNeighbors neighbors = ((IEPortalNeighborHolder) region).ip_getPortalNeighbors();
        if (neighbors != null) {
            neighbors.beginBlock(pos.getX(), pos.getY(), pos.getZ());
        }
        return original.call(region, pos);
    }
    
    @WrapOperation(
        method = "compile",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/block/ModelBlockRenderer;tesselateBlock(Lnet/minecraft/client/renderer/block/BlockQuadOutput;FFFLnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;J)V"
        )
    )
    private void wrapTesselateBlock(
        ModelBlockRenderer renderer, BlockQuadOutput output, float x, float y, float z,
        BlockAndTintGetter level, BlockPos pos, BlockState state, BlockStateModel model, long seed,
        Operation<Void> original
    ) {
        PortalNeighbors neighbors = IEPortalNeighborHolder.get(level);
        if (neighbors == null || !neighbors.drawCutBlock(state, model, part -> original.call(
            renderer, output, x, y, z, level, pos, state, part, seed
        ))) {
            original.call(renderer, output, x, y, z, level, pos, state, model, seed);
        }
    }
}
