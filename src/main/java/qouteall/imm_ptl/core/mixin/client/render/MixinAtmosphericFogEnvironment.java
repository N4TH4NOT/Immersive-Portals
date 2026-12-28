package qouteall.imm_ptl.core.mixin.client.render;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.render.context_management.FogRendererContext;

@Mixin(AtmosphericFogEnvironment.class)
public class MixinAtmosphericFogEnvironment {
    @Inject(method = "updateRainFogState", at = @At("HEAD"), cancellable = true)
    private void onUpdateRainFogState(
        Camera camera, ClientLevel level, DeltaTracker deltaTracker, CallbackInfo ci
    ) {
        if (!FogRendererContext.shouldUpdateRainFog(level)) {
            ci.cancel();
        }
    }
}
