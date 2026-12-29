package qouteall.imm_ptl.core.mixin.client.render.lighting;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.DynamicGpuData;
import org.spongepowered.asm.mixin.Mixin;
import qouteall.imm_ptl.core.render.lighting.ViewShading;

import java.nio.ByteBuffer;

/** {@link ViewShading} */
@Mixin(DynamicGpuData.TerrainTransform.class)
public class MixinDynamicGpuData_TerrainTransform {
    @WrapMethod(method = "write")
    private void wrapWrite(ByteBuffer buffer, Operation<Void> original) {
        ViewShading.writeWithUniform(buffer, DynamicGpuData.TERRAIN_TRANSFORM_UBO_SIZE, original);
    }
}
