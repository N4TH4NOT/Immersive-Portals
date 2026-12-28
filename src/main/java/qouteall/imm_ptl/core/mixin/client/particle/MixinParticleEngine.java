package qouteall.imm_ptl.core.mixin.client.particle;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.TrackingEmitter;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qouteall.imm_ptl.core.ClientWorldLoader;
import qouteall.imm_ptl.core.render.context_management.PortalRendering;
import qouteall.imm_ptl.core.render.context_management.RenderStates;

@Mixin(ParticleEngine.class)
public class MixinParticleEngine {
    @Shadow
    protected ClientLevel level;
    
    // skip particle rendering for far portals
    @Inject(
        method = "extract",
        at = @At("HEAD"),
        cancellable = true
    )
    private void onBeginExtractingParticles(
        ParticlesRenderState particlesRenderState, Frustum frustum, Camera camera,
        float partialTickTime, CallbackInfo ci
    ) {
        if (PortalRendering.isRendering()) {
            if (RenderStates.getRenderedPortalNum() > 4) {
                ci.cancel();
            }
        }
    }
    
    // The emitter generates particles during ticking.
    // Avoid generating the particles into the wrong dimension.
    // Also avoid ticking it more than once per tick.
    @WrapOperation(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/particle/TrackingEmitter;tick()V"
        )
    )
    private void wrapTickEmitter(TrackingEmitter instance, Operation<Void> original) {
        if (ClientWorldLoader.isClientRemoteTicking) {
            return;
        }
        
        ClientLevel oldLevel = level;
        level = ((IEParticle) instance).portal_getWorld();
        try {
            original.call(instance);
        }
        finally {
            level = oldLevel;
        }
    }
}
