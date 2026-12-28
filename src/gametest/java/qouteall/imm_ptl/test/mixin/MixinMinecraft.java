package qouteall.imm_ptl.test.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.test.client.FrameTime;

@Mixin(Minecraft.class)
public class MixinMinecraft {
    @Inject(method = "renderFrame", at = @At("HEAD"))
    private void onBeginFrame(boolean advanceGameTime, CallbackInfo ci) {
        FrameTime.onBeginFrame();
    }
    
    @Inject(method = "renderFrame", at = @At("RETURN"))
    private void onEndFrame(boolean advanceGameTime, CallbackInfo ci) {
        FrameTime.onEndFrame();
    }
}
