package qouteall.imm_ptl.core.mixin.client.render.lighting;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.world.level.CardinalLighting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.render.lighting.ViewShading;

/** {@link ViewShading} */
@Mixin(MovingBlockRenderState.class)
public class MixinMovingBlockRenderState {
    @ModifyReturnValue(method = "cardinalLighting", at = @At("RETURN"))
    private CardinalLighting modifyCardinalLighting(CardinalLighting original) {
        return ViewShading.getCardinalLighting(original);
    }
}
