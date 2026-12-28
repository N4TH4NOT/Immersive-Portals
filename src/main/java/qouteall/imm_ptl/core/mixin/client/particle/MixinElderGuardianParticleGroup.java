package qouteall.imm_ptl.core.mixin.client.particle;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.particle.ElderGuardianParticle;
import net.minecraft.client.particle.ElderGuardianParticleGroup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.render.context_management.RenderStates;

import java.util.stream.Stream;

@Mixin(ElderGuardianParticleGroup.class)
public class MixinElderGuardianParticleGroup {
    @ModifyExpressionValue(
        method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Ljava/util/Queue;stream()Ljava/util/stream/Stream;")
    )
    private Stream<ElderGuardianParticle> filterParticles(Stream<ElderGuardianParticle> original) {
        return original.filter(RenderStates::shouldRenderParticle);
    }
}
