package qouteall.imm_ptl.core.mixin.client.render;

import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import qouteall.imm_ptl.core.render.TerrainBufferSize;

/**
 * Vanilla allocates big buffers because it only has one of these.
 * There is one for every loaded dimension with this mod.
 */
@Mixin(SectionRenderDispatcher.class)
public class MixinSectionRenderDispatcher {
    @ModifyArg(
        method = "<init>",
        at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/StagingBuffer;create(Ljava/lang/String;Lcom/mojang/renderpearl/api/device/GpuDevice;I)Lcom/mojang/blaze3d/vertex/StagingBuffer;"
        )
    )
    private int modifyStagingBufferSize(int size) {
        return TerrainBufferSize.getStagingBufferSize(size);
    }
    
    @ModifyArg(
        method = "lambda$new$0",
        at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/UberGpuBuffer;<init>(Ljava/lang/String;IIILcom/mojang/blaze3d/vertex/StagingBuffer;)V"
        ),
        index = 2
    )
    private int modifyHeapSize(int size) {
        return TerrainBufferSize.getHeapSize(size);
    }
}
