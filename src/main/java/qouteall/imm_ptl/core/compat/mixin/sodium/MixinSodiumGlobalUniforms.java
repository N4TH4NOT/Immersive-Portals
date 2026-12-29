package qouteall.imm_ptl.core.compat.mixin.sodium;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import qouteall.imm_ptl.core.render.lighting.ViewShading;

import java.nio.ByteBuffer;

/** {@link ViewShading} */
@Pseudo
@Mixin(
    targets = "net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager$GlobalUniforms", remap = false
)
public class MixinSodiumGlobalUniforms {
    /** The buffer of Sodium has 256 bytes for it. */
    private static final int ORIGINAL_SIZE = 200;
    
    @WrapMethod(method = "write")
    private void wrapWrite(ByteBuffer buffer, Operation<Void> original) {
        ViewShading.writeWithUniform(buffer, ORIGINAL_SIZE, original);
    }
}
