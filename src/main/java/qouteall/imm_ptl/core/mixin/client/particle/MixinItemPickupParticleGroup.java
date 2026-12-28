package qouteall.imm_ptl.core.mixin.client.particle;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.particle.ItemPickupParticle;
import net.minecraft.client.particle.ItemPickupParticleGroup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import qouteall.imm_ptl.core.render.context_management.RenderStates;

import java.util.stream.Stream;

@Mixin(ItemPickupParticleGroup.class)
public class MixinItemPickupParticleGroup {
    @ModifyExpressionValue(
        method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Ljava/util/Queue;stream()Ljava/util/stream/Stream;")
    )
    private Stream<ItemPickupParticle> filterParticles(Stream<ItemPickupParticle> original) {
        return original.filter(RenderStates::shouldRenderParticle);
    }
}
