package qouteall.imm_ptl.core.compat.mixin.sodium;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.tasks.ChunkBuilderMeshingTask;
import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.ducks.IEPortalNeighborHolder;
import qouteall.imm_ptl.core.ducks.IESodiumBlockRenderer;
import qouteall.imm_ptl.core.render.lighting.PortalNeighbors;

@Mixin(value = ChunkBuilderMeshingTask.class, remap = false)
public class MixinSodiumChunkBuilderMeshingTask {
    @WrapOperation(
        method = "execute(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildContext;Lnet/caffeinemc/mods/sodium/client/util/task/CancellationToken;)Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;",
        at = @At(
            value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/world/LevelSlice;getBlockState(III)Lnet/minecraft/world/level/block/state/BlockState;"
        )
    )
    private BlockState wrapGetBlockState(LevelSlice slice, int x, int y, int z, Operation<BlockState> original) {
        PortalNeighbors neighbors = IEPortalNeighborHolder.get(slice);
        if (neighbors != null) {
            neighbors.beginBlock(x, y, z);
        }
        return original.call(slice, x, y, z);
    }
    
    @WrapOperation(
        method = "execute(Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildContext;Lnet/caffeinemc/mods/sodium/client/util/task/CancellationToken;)Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/ChunkBuildOutput;",
        at = @At(
            value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/pipeline/BlockRenderer;renderModel(Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;)V"
        )
    )
    private void wrapRenderModel(
        BlockRenderer renderer, BlockStateModel model, BlockState state, BlockPos pos, BlockPos origin,
        Operation<Void> original
    ) {
        IESodiumBlockRenderer accessor = (IESodiumBlockRenderer) renderer;
        PortalNeighbors neighbors = accessor.ip_getPortalNeighbors();
        if (neighbors == null || !neighbors.drawCutBlock(state, model, part -> {
            accessor.ip_beginPart();
            original.call(renderer, part, state, pos, origin);
        })) {
            original.call(renderer, model, state, pos, origin);
        }
    }
}
