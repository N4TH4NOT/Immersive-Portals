package qouteall.imm_ptl.core.mixin.client.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ducks.IERotatedItem;

@Mixin(ItemEntityRenderer.class)
public class MixinItemEntityRenderer {
    @Inject(
        method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V",
        at = @At("RETURN")
    )
    private void onExtractRenderState(
        ItemEntity entity, ItemEntityRenderState state, float partialTicks, CallbackInfo ci
    ) {
        ((IERotatedItem) state).ip_setAdditionalSpin(((IERotatedItem) entity).ip_getAdditionalSpin());
    }
    
    @ModifyExpressionValue(
        method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/item/ItemEntity;getSpin(FF)F")
    )
    private float modifySpin(float original, @Local(argsOnly = true) ItemEntityRenderState state) {
        return original + ((IERotatedItem) state).ip_getAdditionalSpin();
    }
}
