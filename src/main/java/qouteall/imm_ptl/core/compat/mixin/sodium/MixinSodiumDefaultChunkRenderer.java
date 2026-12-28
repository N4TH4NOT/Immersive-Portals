package qouteall.imm_ptl.core.compat.mixin.sodium;

import net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.compat.sodium_compatibility.SodiumNestedView;

@Mixin(value = DefaultChunkRenderer.class, remap = false)
public class MixinSodiumDefaultChunkRenderer {
    /**
     * It begins a new buffer for the draw commands. The number of these buffers is the number of frames in flight.
     * The views in the same dimension of the same frame have to share one buffer.
     */
    @Inject(method = "rotate", at = @At("HEAD"), cancellable = true)
    private void onRotate(CallbackInfo ci) {
        if (!SodiumNestedView.isBeginningFrame) {
            ci.cancel();
        }
    }
}
