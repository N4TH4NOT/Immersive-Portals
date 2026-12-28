package qouteall.imm_ptl.core.mixin.client.render;

import net.minecraft.client.renderer.feature.phase.SimpleFeatureRenderPhase;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.render.FeatureClipping;

@Mixin(SimpleFeatureRenderPhase.class)
public class MixinSimpleFeatureRenderPhase {
    @Inject(
        method = "submit(Lnet/minecraft/client/renderer/feature/submit/SubmitNode;)V",
        at = @At("HEAD")
    )
    private void onSubmit(SubmitNode submit, CallbackInfo ci) {
        FeatureClipping.onSubmit(submit);
    }
}
