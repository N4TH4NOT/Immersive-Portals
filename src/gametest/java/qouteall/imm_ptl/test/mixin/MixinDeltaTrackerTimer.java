package qouteall.imm_ptl.test.mixin;

import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.test.client.FrameTime;

@Mixin(DeltaTracker.Timer.class)
public class MixinDeltaTrackerTimer {
    @Inject(method = "getGameTimeDeltaPartialTick", at = @At("HEAD"), cancellable = true)
    private void onGetGameTimeDeltaPartialTick(boolean ignoreFrozen, CallbackInfoReturnable<Float> cir) {
        Float partialTick = FrameTime.partialTick;
        if (partialTick != null) {
            cir.setReturnValue(partialTick);
        }
    }
}
