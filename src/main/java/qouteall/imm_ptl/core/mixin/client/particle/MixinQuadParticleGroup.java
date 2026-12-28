package qouteall.imm_ptl.core.mixin.client.particle;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.QuadParticleGroup;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.ParticleGroupRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qouteall.imm_ptl.core.ducks.IEPortalParticle;
import qouteall.imm_ptl.core.render.context_management.RenderStates;

@Mixin(QuadParticleGroup.class)
public class MixinQuadParticleGroup {
    @Shadow
    @Final
    private QuadParticleRenderState particleTypeRenderState;
    
    // All views share the same state object.
    // The vertices of the outer view are already generated before extracting the inner view.
    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void onBeginExtracting(
        Frustum frustum, Camera camera, float partialTickTime,
        CallbackInfoReturnable<ParticleGroupRenderState> cir
    ) {
        particleTypeRenderState.clear();
    }
    
    // maybe incompatible with sodium and iris
    @WrapWithCondition(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/particle/SingleQuadParticle;extract(Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;Lnet/minecraft/client/Camera;F)V"
        )
    )
    private boolean shouldExtractParticle(
        SingleQuadParticle instance, QuadParticleRenderState particleTypeRenderState,
        Camera camera, float partialTickTime
    ) {
        // the particles that touch a portal are drawn separately
        return ((IEPortalParticle) instance).ip_getTouchedPortals().isEmpty() &&
            RenderStates.shouldRenderParticle(instance);
    }
}
