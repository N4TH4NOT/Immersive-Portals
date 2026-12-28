package qouteall.imm_ptl.core.mixin.client.render;

import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.render.FeatureClipping;

@Mixin(FeatureRenderDispatcher.class)
public class MixinFeatureRenderDispatcher {
    @Inject(
        method = "prepareFrame(Lnet/minecraft/client/renderer/SubmitNodeStorage;)Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;",
        at = @At("RETURN")
    )
    private void onFramePrepared(
        SubmitNodeStorage submitNodeStorage, CallbackInfoReturnable<FeatureRenderDispatcher.PreparedFrame> cir
    ) {
        FeatureClipping.onFinishBuilding();
    }
}
