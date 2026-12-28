package qouteall.imm_ptl.core.mixin.client.render;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.render.FeatureClipping;

import java.util.List;

@Mixin(RenderTypeFeatureRenderer.class)
public abstract class MixinRenderTypeFeatureRenderer<Submit extends SubmitNode> {
    @WrapOperation(
        method = "prepareGroup",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/feature/RenderTypeFeatureRenderer;buildGroup(Lnet/minecraft/client/renderer/feature/FeatureFrameContext;Ljava/util/List;)V"
        )
    )
    private void wrapBuildGroup(
        RenderTypeFeatureRenderer<Submit> instance, FeatureFrameContext context, List<Submit> submits,
        Operation<Void> original
    ) {
        FeatureClipping.buildGroup(submits, list -> original.call(instance, context, list));
    }
    
    @Inject(method = "getVertexBuilder", at = @At("HEAD"))
    private void onGetVertexBuilder(RenderType renderType, CallbackInfoReturnable<VertexConsumer> cir) {
        FeatureClipping.finishCurrentConsumer();
    }
    
    @ModifyReturnValue(method = "getVertexBuilder", at = @At("RETURN"))
    private VertexConsumer modifyVertexBuilder(VertexConsumer original, RenderType renderType) {
        return FeatureClipping.wrapVertexConsumer(original, renderType);
    }
}
