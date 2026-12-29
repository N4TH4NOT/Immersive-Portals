package qouteall.imm_ptl.core.mixin.client.render.lighting;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.DynamicGpuData;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.render.lighting.ViewShading;

/** {@link ViewShading} */
@Mixin(DynamicGpuData.class)
public class MixinDynamicGpuData {
    @ModifyExpressionValue(
        method = "<init>",
        at = @At(
            value = "FIELD", opcode = Opcodes.GETSTATIC,
            target = "Lnet/minecraft/client/renderer/DynamicGpuData;TERRAIN_TRANSFORM_UBO_SIZE:I"
        )
    )
    private int modifyTerrainUniformSize(int original) {
        return ViewShading.getSizeWithUniform(original);
    }
}
