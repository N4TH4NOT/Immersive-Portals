package qouteall.imm_ptl.test.mixin;

import net.minecraft.core.Direction;
import net.minecraft.world.level.CardinalLighting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.test.client.FrameTime;

@Mixin(CardinalLighting.class)
public class MixinCardinalLighting {
    @Inject(method = "byFace", at = @At("HEAD"), cancellable = true)
    private void onGetByFace(Direction direction, CallbackInfoReturnable<Float> cir) {
        if (FrameTime.isLightingFlat) {
            cir.setReturnValue(1F);
        }
    }
}
