package qouteall.imm_ptl.core.compat.mixin.iris;

import net.irisshaders.iris.pathways.HandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.render.context_management.WorldRenderInfo;

@Mixin(value = HandRenderer.class, remap = false)
public class MixinIrisHandRenderer {
    // With shader packs, Iris renders the hand as a part of the world
    @Inject(method = "canRender", at = @At("HEAD"), cancellable = true)
    private void onCanRender(CallbackInfoReturnable<Boolean> cir) {
        if (WorldRenderInfo.isRendering() && !WorldRenderInfo.getTopRenderInfo().doRenderHand) {
            cir.setReturnValue(false);
        }
    }
}
